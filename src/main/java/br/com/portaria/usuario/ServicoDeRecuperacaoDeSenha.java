package br.com.portaria.usuario;

import br.com.portaria.Fuso;
import br.com.portaria.email.CaixaDeSaida;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Recuperação de acesso para quem esqueceu a senha.
 *
 * As quatro decisões de segurança deste fluxo, e o porquê de cada uma:
 *
 * 1. O banco guarda o HASH do token, nunca o token. Um vazamento do banco não
 *    entrega o acesso de ninguém.
 * 2. O token tem validade curta e é de USO ÚNICO. Um link antigo, esquecido na
 *    caixa de entrada, não vira uma porta permanente.
 * 3. Pedir a recuperação devolve SEMPRE a mesma resposta, exista ou não a conta.
 *    Responder "e-mail não encontrado" entregaria a lista de usuários a quem
 *    quisesse descobri-la, um endereço por vez.
 * 4. Pedir um token novo invalida os anteriores. Só o último link vale.
 *
 * A decisão 3 depende de o e-mail sair pela CaixaDeSaida, depois do commit e
 * fora da requisição. Enviado aqui dentro, o tempo de resposta e a falha do
 * SMTP voltariam a diferenciar quem tem conta de quem não tem.
 */
@Service
public class ServicoDeRecuperacaoDeSenha {

    private static final Logger log = LoggerFactory.getLogger(ServicoDeRecuperacaoDeSenha.class);

    private static final Duration VALIDADE = Duration.ofMinutes(30);

    /**
     * O convite para a equipe vale mais tempo que a recuperação de senha.
     * Quem pede recuperação está na frente do computador agora; quem é
     * convidado pode só abrir o e-mail no fim de semana.
     */
    private static final Duration VALIDADE_DO_CONVITE = Duration.ofDays(7);

    /**
     * O cadastro fica no meio: quem acabou de se cadastrar costuma abrir o
     * e-mail na hora, mas pode estar sem sinal ou no celular errado.
     */
    private static final Duration VALIDADE_DO_CADASTRO = Duration.ofDays(1);
    private static final int BYTES_DO_TOKEN = 32;

    private final RepositorioDeUsuarios usuarios;
    private final RepositorioDeTokensDeRecuperacao tokens;
    private final ServicoDeUsuarios servicoDeUsuarios;
    private final CaixaDeSaida caixaDeSaida;

    private final SecureRandom sorteador = new SecureRandom();

    public ServicoDeRecuperacaoDeSenha(RepositorioDeUsuarios usuarios,
                                       RepositorioDeTokensDeRecuperacao tokens,
                                       ServicoDeUsuarios servicoDeUsuarios,
                                       CaixaDeSaida caixaDeSaida) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.servicoDeUsuarios = servicoDeUsuarios;
        this.caixaDeSaida = caixaDeSaida;
    }

    /** Recusa por regra de negócio, não por falha técnica. */
    public static class TokenInvalido extends RuntimeException {
        public TokenInvalido(String mensagem) {
            super(mensagem);
        }
    }

    /**
     * Gera o link de recuperação e o entrega ao e-mail informado.
     *
     * Não devolve nada e não lança exceção quando o e-mail não existe: quem
     * chama não deve conseguir distinguir os dois casos, nem por retorno, nem
     * por tempo de resposta perceptível. Por isso a mensagem é só postada: o
     * envio de verdade acontece depois que esta requisição já respondeu.
     */
    @Transactional
    public void solicitar(String email, String urlBase) {
        Optional<Usuario> encontrado = usuarios.findByEmail(Usuario.normalizarEmail(email));

        if (encontrado.isEmpty()) {
            log.info("Recuperação pedida para e-mail sem conta; nada foi enviado.");
            return;
        }

        Usuario usuario = encontrado.get();

        // Só o link mais recente vale.
        tokens.findByUsuarioIdAndUsadoEmIsNull(usuario.getId())
                .forEach(TokenDeRecuperacao::invalidar);

        String link = urlBase + "/redefinir-senha?token=" + gerarToken(usuario, VALIDADE);
        caixaDeSaida.postar(usuario.getEmail(), "Portaria - redefinicao de senha",
                corpoDaRecuperacao(usuario, link));
    }

    /**
     * Convida alguém a assumir a própria conta, definindo a senha.
     *
     * Reaproveita inteiramente o mecanismo da recuperação: mesmo sorteio, mesmo
     * hash, mesma tela de definir senha, mesmo uso único. Muda a validade e o
     * texto. Inventar um segundo mecanismo de token para convite seria duplicar
     * as mesmas quatro decisões de segurança e manter as duas em sincronia.
     */
    @Transactional
    public void convidar(Usuario usuario, String nomeDoEvento, boolean organizador, String urlBase) {
        tokens.findByUsuarioIdAndUsadoEmIsNull(usuario.getId())
                .forEach(TokenDeRecuperacao::invalidar);

        String link = urlBase + "/redefinir-senha?token=" + gerarToken(usuario, VALIDADE_DO_CONVITE);
        caixaDeSaida.postar(usuario.getEmail(), "Portaria - convite para a equipe do evento",
                corpoDoConvite(usuario, nomeDoEvento, organizador, link));
    }

    /**
     * Manda a quem se cadastrou o link para definir a senha. É o mesmo
     * mecanismo do convite, com outro texto e outra validade.
     */
    @Transactional
    public void confirmarCadastro(Usuario usuario, String urlBase) {
        tokens.findByUsuarioIdAndUsadoEmIsNull(usuario.getId())
                .forEach(TokenDeRecuperacao::invalidar);

        String link = urlBase + "/redefinir-senha?token=" + gerarToken(usuario, VALIDADE_DO_CADASTRO);
        caixaDeSaida.postar(usuario.getEmail(), "Portaria - confirme seu cadastro",
                corpoDoCadastro(usuario, link));
    }

    /**
     * Alguém tentou se cadastrar com um e-mail que já tem conta. A tela de
     * cadastro responde igual nos dois casos; quem fica sabendo é só o dono do
     * e-mail, na própria caixa de entrada. Nenhum token é gerado: quem quiser
     * entrar e não lembra a senha usa a recuperação, como sempre.
     */
    public void avisarContaExistente(Usuario usuario, String urlBase) {
        caixaDeSaida.postar(usuario.getEmail(), "Portaria - voce ja tem conta",
                corpoDaContaExistente(usuario, urlBase));
    }

    private String gerarToken(Usuario usuario, Duration validade) {
        String token = sortearToken();
        tokens.save(new TokenDeRecuperacao(usuario, hashDe(token),
                LocalDateTime.now(Fuso.BRASILIA).plus(validade)));
        return token;
    }

    @Transactional(readOnly = true)
    public TokenDeRecuperacao exigirTokenValido(String token) {
        return tokens.buscarPorHashComUsuario(hashDe(token))
                .filter(TokenDeRecuperacao::estaValido)
                .orElseThrow(() -> new TokenInvalido(
                        "Este link de recuperação é inválido ou já expirou. Peça um novo."));
    }

    @Transactional
    public void redefinir(String token, String novaSenha) {
        TokenDeRecuperacao registro = tokens.buscarPorHashComUsuario(hashDe(token))
                .filter(TokenDeRecuperacao::estaValido)
                .orElseThrow(() -> new TokenInvalido(
                        "Este link de recuperação é inválido ou já expirou. Peça um novo."));

        servicoDeUsuarios.definirSenhaSemConferirAtual(registro.getUsuario(), novaSenha);

        registro.marcarComoUsado();
        tokens.save(registro);
    }

    /** 32 bytes aleatórios em Base64 sem preenchimento: seguro e cabe numa URL. */
    private String sortearToken() {
        byte[] bytes = new byte[BYTES_DO_TOKEN];
        sorteador.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashDe(String token) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossivel) {
            // SHA-256 é exigido de toda implementação da plataforma Java.
            throw new IllegalStateException("SHA-256 indisponível nesta JVM", impossivel);
        }
    }

    private String corpoDaRecuperacao(Usuario usuario, String link) {
        return """
               Olá, %s.

               Recebemos um pedido para redefinir a senha da sua conta no Portaria.
               Para escolher uma senha nova, acesse o endereço abaixo:

               %s

               O link vale por %d minutos e só pode ser usado uma vez.

               Se não foi você quem pediu, ignore esta mensagem: nada muda na
               sua conta enquanto o link não for aberto.
               """.formatted(usuario.getNome(), link, VALIDADE.toMinutes());
    }

    private String corpoDoCadastro(Usuario usuario, String link) {
        return """
               Olá, %s.

               Recebemos o seu cadastro no Portaria, o sistema de inscrições e
               controle de entrada para eventos presenciais.

               Para confirmar o e-mail e criar sua senha, abra:

               %s

               O link vale por %d horas e só pode ser usado uma vez.

               Se não foi você quem se cadastrou, ignore esta mensagem: sem
               abrir o link, ninguém consegue entrar com este e-mail.
               """.formatted(usuario.getNome(), link, VALIDADE_DO_CADASTRO.toHours());
    }

    private String corpoDaContaExistente(Usuario usuario, String urlBase) {
        return """
               Olá, %s.

               Alguém tentou criar uma conta no Portaria com este e-mail, mas
               você já tem uma. Nada foi alterado nela.

               Para entrar:                 %s/login
               Se não lembra a senha:       %s/recuperar-senha

               Se não foi você, ignore esta mensagem.
               """.formatted(usuario.getNome(), urlBase, urlBase);
    }

    private String corpoDoConvite(Usuario usuario, String nomeDoEvento, boolean organizador,
                                  String link) {
        String papel = organizador
                ? "organizador, e pode editar o evento, acompanhar as inscrições e montar a equipe"
                : "colaborador, e vai trabalhar na portaria registrando a entrada dos participantes";
        return """
               Olá, %s.

               Você foi incluído na equipe de organização do evento "%s" no
               Portaria, o sistema que controla a entrada dos participantes.
               Seu papel é de %s.

               Para criar sua senha e acessar o evento, abra:

               %s

               O link vale por %d dias e só pode ser usado uma vez.

               Cada pessoa da equipe tem a própria conta: é assim que o sistema
               registra quem liberou a entrada de cada participante.
               """.formatted(usuario.getNome(), nomeDoEvento, papel, link, VALIDADE_DO_CONVITE.toDays());
    }
}
