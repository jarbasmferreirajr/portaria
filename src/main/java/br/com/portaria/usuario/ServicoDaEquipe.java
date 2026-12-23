package br.com.portaria.usuario;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.RepositorioDeEventos;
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
 *
 * Toda alteração da equipe trava o evento antes de conferir e gravar. Remover e
 * rebaixar contam os organizadores, e dois organizadores tirando um ao outro no
 * mesmo instante passariam juntos pela contagem. Incluir e copiar conferem se a
 * pessoa já está na equipe, e duas inclusões simultâneas da mesma pessoa
 * passariam juntas pela conferência: a restrição única do banco barraria a
 * segunda, mas como erro 500. Com a trava, a segunda espera a primeira gravar e
 * recebe a recusa normal.
 */
@Service
public class ServicoDaEquipe {

    private final RepositorioDaEquipe equipe;
    private final RepositorioDeEventos eventos;
    private final RepositorioDeUsuarios usuarios;
    private final ServicoDeUsuarios servicoDeUsuarios;
    private final ServicoDeRecuperacaoDeSenha convites;

    public ServicoDaEquipe(RepositorioDaEquipe equipe,
                           RepositorioDeEventos eventos,
                           RepositorioDeUsuarios usuarios,
                           ServicoDeUsuarios servicoDeUsuarios,
                           ServicoDeRecuperacaoDeSenha convites) {
        this.equipe = equipe;
        this.eventos = eventos;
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

    /** O saldo de uma cópia de equipe, para a tela contar o que aconteceu. */
    public record ResultadoDaCopia(int incluidos, int jaEstavam, int convidados) {
    }

    /**
     * Quem teve o papel trocado. Montado dentro da transação: fora dela, a
     * conta do membro já não pode ser carregada (open-in-view está desligado).
     */
    public record MudancaDePapel(String nome, String email, PapelNaEquipe papel) {
    }

    @Transactional(readOnly = true)
    public List<MembroDaEquipe> listar(Long eventoId) {
        return equipe.listarPorEvento(eventoId);
    }

    /** Os eventos de onde esta pessoa pode copiar uma equipe: os que ela organiza. */
    @Transactional(readOnly = true)
    public List<Evento> eventosParaCopiar(String email, Long eventoAtualId) {
        return equipe.eventosComPapel(Usuario.normalizarEmail(email), PapelNaEquipe.ORGANIZADOR, eventoAtualId);
    }

    /**
     * Traz para este evento a equipe de outro, com o mesmo papel e a mesma
     * função de cada pessoa. É o caso do motoclube que faz o encontro de
     * março e o de setembro com a mesma gente.
     *
     * Quem já está nesta equipe fica como está: a cópia só acrescenta, nunca
     * muda papel nem tira ninguém. Quem tem conta e senha entra sem e-mail,
     * como na inclusão manual; quem nunca definiu a senha recebe convite.
     *
     * A ORIGEM precisa ser um evento que quem copia também organiza. O filtro
     * de segurança só protege o evento da URL, que é o destino; a origem vem
     * do formulário, e sem esta conferência um organizador copiaria a equipe
     * de qualquer evento do sistema, e com ela nomes e e-mails de outra equipe.
     */
    @Transactional
    public ResultadoDaCopia copiar(Evento destino, Long origemId, String emailDeQuemCopia, String urlBase) {
        if (origemId.equals(destino.getId())) {
            throw new InclusaoRecusada("Escolha um evento diferente deste.");
        }
        if (!equipe.temPapel(origemId, Usuario.normalizarEmail(emailDeQuemCopia), PapelNaEquipe.ORGANIZADOR)) {
            throw new InclusaoRecusada("Você só pode copiar a equipe de um evento que você organiza.");
        }
        // Só o destino recebe gente nova; a origem é apenas lida.
        travarEvento(destino.getId());

        int incluidos = 0;
        int jaEstavam = 0;
        int convidados = 0;
        for (MembroDaEquipe membro : equipe.listarPorEvento(origemId)) {
            Usuario pessoa = membro.getUsuario();
            if (equipe.existsByEventoIdAndUsuarioId(destino.getId(), pessoa.getId())) {
                jaEstavam++;
                continue;
            }
            equipe.save(new MembroDaEquipe(destino, pessoa, membro.getPapel(), membro.getFuncao()));
            incluidos++;
            if (!pessoa.isAcessoDefinido()) {
                convites.convidar(pessoa, destino.getNome(), membro.isOrganizador(), urlBase);
                convidados++;
            }
        }
        return new ResultadoDaCopia(incluidos, jaEstavam, convidados);
    }

    /**
     * Inclui alguém na equipe do evento, como organizador ou colaborador.
     *
     * Se a pessoa já tem conta -- porque organiza outro evento, ou já trabalhou
     * em algum -- o vínculo é só criado. Não se cria uma segunda conta para o
     * mesmo e-mail, nem se reenvia convite para quem já tem senha.
     *
     * LIMITAÇÃO CONHECIDA: a trava é por evento. Dois eventos DIFERENTES
     * convidando no mesmo instante o mesmo e-mail que ainda não tem conta (ou um
     * convite e um cadastro público simultâneos) não esperam um pelo outro: os
     * dois veem a conta ausente, e o segundo a criar esbarra na restrição única
     * de usuario.email, como erro. Nenhum dado fica inconsistente, e a segunda
     * tentativa funciona, porque aí a conta já existe. Exige duas equipes
     * convidando a mesma pessoa nova no mesmo segundo; fica registrado aqui.
     */
    @Transactional
    public Resultado incluir(Evento evento, String nome, String email, PapelNaEquipe papel,
                             String funcao, String urlBase) {
        travarEvento(evento.getId());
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
     * A contagem de organizadores acontece com o evento travado: veja o topo
     * da classe.
     */
    @Transactional
    public String remover(Long eventoId, Long membroId) {
        travarEvento(eventoId);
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

    /**
     * Troca o papel de quem já está na equipe, sem remover e incluir de novo:
     * a função, a conta e o convite pendente ficam como estão.
     *
     * Rebaixar o único organizador é recusado pelo mesmo motivo da remoção, e
     * com a mesma trava. Pedir o papel que a pessoa já tem não muda nada.
     */
    @Transactional
    public MudancaDePapel mudarPapel(Long eventoId, Long membroId, PapelNaEquipe novoPapel) {
        travarEvento(eventoId);
        MembroDaEquipe membro = exigirMembro(eventoId, membroId);
        Usuario pessoa = membro.getUsuario();
        if (membro.getPapel() != novoPapel) {
            if (membro.isOrganizador()
                    && equipe.countByEventoIdAndPapel(eventoId, PapelNaEquipe.ORGANIZADOR) <= 1) {
                throw new InclusaoRecusada("Todo evento precisa de pelo menos um organizador. "
                        + "Torne outra pessoa organizadora antes de mudar o papel de " + pessoa.getNome() + ".");
            }
            membro.mudarPapel(novoPapel);
        }
        return new MudancaDePapel(pessoa.getNome(), pessoa.getEmail(), novoPapel);
    }

    private void travarEvento(Long eventoId) {
        eventos.travar(eventoId)
                .orElseThrow(() -> new InclusaoRecusada("Este evento não existe mais."));
    }

    private MembroDaEquipe exigirMembro(Long eventoId, Long membroId) {
        return equipe.buscarNoEvento(eventoId, membroId)
                .orElseThrow(() -> new InclusaoRecusada("Esta pessoa não está na equipe deste evento."));
    }
}
