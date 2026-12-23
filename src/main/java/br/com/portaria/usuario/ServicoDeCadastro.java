package br.com.portaria.usuario;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Cadastro público: a pessoa cria a própria conta, e com ela pode criar
 * eventos e organizar os que criar.
 *
 * A conta nasce como a do convite: existe, mas só dá acesso depois que a
 * pessoa abre o link enviado ao e-mail e define a senha. Isso confirma que o
 * e-mail é dela, e uma conta criada com o e-mail de outra pessoa nunca chega
 * a ser usada.
 *
 * Mesma regra da recuperação de senha: a tela responde IGUAL, exista ou não
 * uma conta com o e-mail. Quem já tem conta recebe, no e-mail, um aviso com o
 * caminho para entrar, e mais ninguém fica sabendo. Para que nem o tempo de
 * resposta diferencie os casos, o trabalho todo acontece em segundo plano:
 * criar a conta passa pelo BCrypt, que leva um tempo perceptível, e só um dos
 * dois caminhos faria isso dentro da requisição.
 *
 * LIMITAÇÃO CONHECIDA: não há limite de pedidos. Alguém pode cadastrar muitos
 * e-mails, ou o mesmo várias vezes, e cada pedido gera uma mensagem. Contas
 * nunca confirmadas não dão acesso a nada, mas ocupam espaço, e as mensagens
 * chegam à caixa de entrada de quem não pediu. Limitar pedidos por endereço
 * de origem é trabalho da implantação na AWS, no PI-II.
 */
@Service
public class ServicoDeCadastro {

    private final RepositorioDeUsuarios usuarios;
    private final ServicoDeUsuarios servicoDeUsuarios;
    private final ServicoDeRecuperacaoDeSenha confirmacoes;

    public ServicoDeCadastro(RepositorioDeUsuarios usuarios, ServicoDeUsuarios servicoDeUsuarios,
                             ServicoDeRecuperacaoDeSenha confirmacoes) {
        this.usuarios = usuarios;
        this.servicoDeUsuarios = servicoDeUsuarios;
        this.confirmacoes = confirmacoes;
    }

    /**
     * Volta na hora para quem chamou; o cadastro acontece em segundo plano.
     * Uma falha aqui, como dois pedidos simultâneos com o mesmo e-mail, fica
     * no log e não chega à tela, que já respondeu.
     */
    @Async
    @Transactional
    public void solicitar(String nome, String email, String urlBase) {
        String normalizado = Usuario.normalizarEmail(email);
        Optional<Usuario> existente = usuarios.findByEmail(normalizado);

        if (existente.isPresent()) {
            Usuario pessoa = existente.get();
            if (pessoa.isAcessoDefinido()) {
                confirmacoes.avisarContaExistente(pessoa, urlBase);
            } else {
                // Conta criada por convite, ou por um cadastro anterior, e
                // nunca confirmada: um link novo resolve, e invalida os velhos.
                confirmacoes.confirmarCadastro(pessoa, urlBase);
            }
            return;
        }

        Usuario nova = servicoDeUsuarios.criarAguardandoConvite(nome.trim(), normalizado);
        confirmacoes.confirmarCadastro(nova, urlBase);
    }
}
