package br.com.portaria.inscricao;

import br.com.portaria.NaoEncontrado;
import br.com.portaria.evento.Evento;
import br.com.portaria.evento.RepositorioDeEventos;
import br.com.portaria.usuario.Usuario;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/**
 * Regra de negócio das inscrições.
 */
@Service
public class ServicoDeInscricoes {

    /** Nome da restrição de V1 que impede o mesmo e-mail duas vezes no evento. */
    private static final String RESTRICAO_EMAIL_NO_EVENTO = "uk_inscricao_evento_email";

    private static final String MENSAGEM_EMAIL_REPETIDO = "Este e-mail já possui inscrição neste evento.";

    private final RepositorioDeInscricoes inscricoes;
    private final RepositorioDeEventos eventos;
    private final GeradorDeCodigo geradorDeCodigo;

    public ServicoDeInscricoes(RepositorioDeInscricoes inscricoes, RepositorioDeEventos eventos,
                               GeradorDeCodigo geradorDeCodigo) {
        this.inscricoes = inscricoes;
        this.eventos = eventos;
        this.geradorDeCodigo = geradorDeCodigo;
    }

    /** Inscrição recusada por uma regra de negócio, não por falha técnica. */
    public static class InscricaoRecusada extends RuntimeException {
        public InscricaoRecusada(String mensagem) {
            super(mensagem);
        }
    }

    /**
     * Cria a inscrição e devolve o código de acesso.
     *
     * A capacidade é conferida com o evento TRAVADO. Contar os inscritos e
     * depois gravar seria um check-then-act: duas requisições simultâneas para
     * a última vaga contariam o mesmo número e passariam juntas. Com a trava,
     * a segunda espera a primeira terminar e já conta a inscrição dela. A trava
     * dura só esta transação e vale só para este evento.
     *
     * O e-mail, ao contrário, não depende só da checagem: o banco tem a
     * restrição única (evento, e-mail), e por isso ele é gravado normalizado.
     * Sem a normalização, "Ana@X.com" e "ana@x.com" seriam e-mails diferentes
     * para a restrição. Com ela, duas inscrições simultâneas com o mesmo
     * endereço esbarram no banco, e a segunda recebe a mesma recusa de quem
     * chegou depois pelo caminho normal, em vez de um erro 500.
     *
     * A checagem continua ignorando maiúsculas porque inscrições anteriores a
     * esta regra foram gravadas como digitadas.
     */
    @Transactional
    public Inscricao inscrever(Evento evento, String nome, String email, String telefone,
                               String motoclube, String cidade) {
        Evento travado = eventos.travar(evento.getId())
                .orElseThrow(() -> new NaoEncontrado("Evento não encontrado: " + evento.getId()));
        if (travado.isEncerrado()) {
            throw new InscricaoRecusada("As inscrições para este evento foram encerradas.");
        }
        long jaInscritos = inscricoes.countByEventoId(travado.getId());
        if (jaInscritos >= travado.getCapacidade()) {
            throw new InscricaoRecusada("As vagas para este evento se esgotaram.");
        }
        String emailNormalizado = Usuario.normalizarEmail(email);
        if (inscricoes.existsByEventoIdAndEmailIgnoreCase(travado.getId(), emailNormalizado)) {
            throw new InscricaoRecusada(MENSAGEM_EMAIL_REPETIDO);
        }
        String codigo = geradorDeCodigo.gerar();
        try {
            // saveAndFlush, e não save: o INSERT precisa acontecer aqui dentro,
            // para que a violação da restrição seja capturada por este bloco.
            return inscricoes.saveAndFlush(new Inscricao(travado, nome, emailNormalizado,
                    telefone, motoclube, cidade, codigo));
        } catch (DataIntegrityViolationException violacao) {
            if (violouRestricaoDeEmail(violacao)) {
                throw new InscricaoRecusada(MENSAGEM_EMAIL_REPETIDO);
            }
            throw violacao;
        }
    }

    /**
     * O H2 escreve o nome da restrição em maiúsculas e o PostgreSQL em
     * minúsculas; a comparação ignora a diferença. Qualquer outra violação,
     * como a do código único, segue adiante como falha técnica.
     */
    private static boolean violouRestricaoDeEmail(DataIntegrityViolationException violacao) {
        String mensagem = violacao.getMostSpecificCause().getMessage();
        return mensagem != null
                && mensagem.toLowerCase(Locale.ROOT).contains(RESTRICAO_EMAIL_NO_EVENTO);
    }

    @Transactional(readOnly = true)
    public List<Inscricao> listarDoEvento(Long eventoId) {
        return inscricoes.findByEventoIdOrderByNomeAsc(eventoId);
    }

    @Transactional(readOnly = true)
    public long contarDoEvento(Long eventoId) {
        return inscricoes.countByEventoId(eventoId);
    }

    /**
     * A inscrição de um código, desde que pertença ao evento do link.
     *
     * O código sozinho não basta: sem conferir o evento, o endereço
     * /e/evento-a/confirmado/CODIGO mostraria uma inscrição do evento B com o
     * cabeçalho do evento A. Código de outro evento responde como inexistente.
     */
    @Transactional(readOnly = true)
    public Inscricao confirmacao(String identificadorPublico, String codigo) {
        return inscricoes.buscarPorCodigoComEvento(codigo)
                .filter(inscricao -> inscricao.getEvento().getIdentificadorPublico()
                        .equals(identificadorPublico))
                .orElseThrow(() -> new NaoEncontrado("Inscrição não encontrada neste evento: " + codigo));
    }
}
