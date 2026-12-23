package br.com.portaria.usuario;

import br.com.portaria.evento.Evento;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * A equipe de organização de um evento: quem o administra e quem trabalha
 * nele no dia.
 *
 * Cada membro tem CONTA PRÓPRIA. A alternativa -- um login de portaria
 * compartilhado -- pareceria mais simples, mas destruiria a coluna
 * registrado_por da tabela check_in: ela continuaria preenchida, só que com um
 * nome que não corresponde a ninguém. Um dado errado é pior que um dado
 * ausente, porque ninguém desconfia dele.
 *
 * Todos os organizadores de um evento têm o mesmo poder. A única regra entre
 * eles é que o evento nunca fica sem nenhum: sem organizador, ninguém mais
 * conseguiria administrá-lo.
 */
@Service
public class ServicoDaEquipe {

    private final RepositorioDaEquipe equipe;
    private final RepositorioDeUsuarios usuarios;
    private final ServicoDeUsuarios servicoDeUsuarios;
    private final ServicoDeRecuperacaoDeSenha convites;

    public ServicoDaEquipe(RepositorioDaEquipe equipe,
                           RepositorioDeUsuarios usuarios,
                           ServicoDeUsuarios servicoDeUsuarios,
                           ServicoDeRecuperacaoDeSenha convites) {
        this.equipe = equipe;
        this.usuarios = usuarios;
        this.servicoDeUsuarios = servicoDeUsuarios;
        this.convites = convites;
    }

    /** Recusa por regra de negócio, não por falha técnica. */
    public static class InclusaoRecusada extends RuntimeException {
        public InclusaoRecusada(String mensagem) {
            super(mensagem);
        }
    }

    /** O que aconteceu, para a tela saber o que dizer ao organizador. */
    public enum Resultado {
        /** Pessoa nova: conta criada e convite enviado para ela definir a senha. */
        CONVIDADO,
        /** Já tinha conta no sistema: apenas incluída na equipe. */
        VINCULADO
    }

    @Transactional(readOnly = true)
    public List<MembroDaEquipe> listar(Long eventoId) {
        return equipe.listarPorEvento(eventoId);
    }

    /**
     * Inclui alguém na equipe do evento, como organizador ou colaborador.
     *
     * Se a pessoa já tem conta -- porque organiza outro evento, ou já trabalhou
     * em algum -- o vínculo é só criado. Não se cria uma segunda conta para o
     * mesmo e-mail, nem se reenvia convite para quem já tem senha.
     */
    @Transactional
    public Resultado incluir(Evento evento, String nome, String email, PapelNaEquipe papel,
                             String funcao, String urlBase) {
        String normalizado = Usuario.normalizarEmail(email);
        Optional<Usuario> existente = usuarios.findByEmail(normalizado);

        Usuario pessoa;
        Resultado resultado;

        if (existente.isPresent()) {
            pessoa = existente.get();
            if (equipe.existsByEventoIdAndUsuarioId(evento.getId(), pessoa.getId())) {
                throw new InclusaoRecusada(pessoa.getNome() + " já está na equipe deste evento.");
            }
            // A conta existir não significa que a pessoa consiga entrar: pode
            // ter sido convidada antes, nunca ter aberto o link e ter sido
            // removida. Nesse caso ela precisa de convite de novo.
            resultado = pessoa.isAcessoDefinido() ? Resultado.VINCULADO : Resultado.CONVIDADO;
        } else {
            pessoa = servicoDeUsuarios.criarAguardandoConvite(nome, normalizado);
            resultado = Resultado.CONVIDADO;
        }

        equipe.save(new MembroDaEquipe(evento, pessoa, papel, funcao));

        if (resultado == Resultado.CONVIDADO) {
            convites.convidar(pessoa, evento.getNome(), papel == PapelNaEquipe.ORGANIZADOR, urlBase);
        }
        return resultado;
    }

    /**
     * Reenvia o convite. Serve para quem perdeu o e-mail, deixou o link expirar
     * ou simplesmente nunca abriu -- sem precisar remover e incluir de novo.
     */
    @Transactional
    public String reenviarConvite(Long eventoId, Long membroId, String urlBase) {
        MembroDaEquipe membro = exigirMembro(eventoId, membroId);

        Usuario pessoa = membro.getUsuario();
        if (pessoa.isAcessoDefinido()) {
            throw new InclusaoRecusada(pessoa.getNome()
                    + " já definiu a senha e consegue entrar. Se esqueceu, use \"Esqueci minha senha\".");
        }

        convites.convidar(pessoa, membro.getEvento().getNome(), membro.isOrganizador(), urlBase);
        return pessoa.getEmail();
    }

    /**
     * Tira a pessoa da equipe e devolve o e-mail dela. A CONTA permanece, e os
     * check-ins que a pessoa registrou continuam atribuídos a ela -- apagar o
     * histórico de quem saiu inutilizaria o próprio registro de presença.
     *
     * LIMITAÇÃO CONHECIDA: dois organizadores removendo um ao outro no mesmo
     * instante passam juntos pela contagem e deixam o evento sem organizador.
     * Exige duas pessoas clicando ao mesmo tempo, uma sobre a outra; fica
     * registrado aqui, como a capacidade em ServicoDeInscricoes.
     */
    @Transactional
    public String remover(Long eventoId, Long membroId) {
        MembroDaEquipe membro = exigirMembro(eventoId, membroId);
        if (membro.isOrganizador()
                && equipe.countByEventoIdAndPapel(eventoId, PapelNaEquipe.ORGANIZADOR) <= 1) {
            throw new InclusaoRecusada("Todo evento precisa de pelo menos um organizador. "
                    + "Inclua outro organizador antes de remover " + membro.getUsuario().getNome() + ".");
        }
        String email = membro.getUsuario().getEmail();
        equipe.delete(membro);
        return email;
    }

    private MembroDaEquipe exigirMembro(Long eventoId, Long membroId) {
        return equipe.buscarNoEvento(eventoId, membroId)
                .orElseThrow(() -> new InclusaoRecusada("Esta pessoa não está na equipe deste evento."));
    }
}
