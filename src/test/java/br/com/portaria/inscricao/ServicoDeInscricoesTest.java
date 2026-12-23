package br.com.portaria.inscricao;

import br.com.portaria.NaoEncontrado;
import br.com.portaria.evento.Evento;
import br.com.portaria.evento.RepositorioDeEventos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ServicoDeInscricoesTest {

    private RepositorioDeInscricoes repositorio;
    private GeradorDeCodigo gerador;
    private ServicoDeInscricoes servico;
    private Evento evento;

    @BeforeEach
    void preparar() {
        repositorio = mock(RepositorioDeInscricoes.class);
        gerador = mock(GeradorDeCodigo.class);
        RepositorioDeEventos eventos = mock(RepositorioDeEventos.class);
        servico = new ServicoDeInscricoes(repositorio, eventos, gerador);
        evento = mock(Evento.class);
        when(evento.getId()).thenReturn(4L);
        when(evento.getCapacidade()).thenReturn(2);
        // A inscrição relê o evento com trava; aqui, a releitura devolve o mesmo.
        when(eventos.travar(4L)).thenReturn(Optional.of(evento));
    }

    @Test
    void inscreveQuandoHaVaga() {
        when(repositorio.countByEventoId(4L)).thenReturn(1L);
        when(repositorio.existsByEventoIdAndEmailIgnoreCase(4L, "ana@example.com")).thenReturn(false);
        when(gerador.gerar()).thenReturn("ABC234");
        when(repositorio.saveAndFlush(any(Inscricao.class))).thenAnswer(invocacao -> invocacao.getArgument(0));

        Inscricao resultado = servico.inscrever(evento, "Ana", "ana@example.com", null, null, "Gaspar");

        assertThat(resultado.getEvento()).isSameAs(evento);
        assertThat(resultado.getNome()).isEqualTo("Ana");
        assertThat(resultado.getCodigo()).isEqualTo("ABC234");
        verify(repositorio).saveAndFlush(any(Inscricao.class));
    }

    @Test
    void gravaEmailNormalizado() {
        when(repositorio.countByEventoId(4L)).thenReturn(0L);
        when(gerador.gerar()).thenReturn("ABC234");
        when(repositorio.saveAndFlush(any(Inscricao.class))).thenAnswer(invocacao -> invocacao.getArgument(0));

        Inscricao resultado = servico.inscrever(evento, "Ana", "  Ana@Example.COM ", null, null, null);

        // A restrição única do banco só protege se o e-mail chegar a ela
        // sempre na mesma forma.
        assertThat(resultado.getEmail()).isEqualTo("ana@example.com");
        verify(repositorio).existsByEventoIdAndEmailIgnoreCase(4L, "ana@example.com");
    }

    @Test
    void inscricaoSimultaneaComMesmoEmailViraRecusa() {
        when(repositorio.countByEventoId(4L)).thenReturn(0L);
        when(gerador.gerar()).thenReturn("ABC234");
        // As duas requisições passaram pela checagem; o banco barra a segunda.
        // O nome da restrição chega em maiúsculas, como o H2 escreve.
        when(repositorio.saveAndFlush(any(Inscricao.class))).thenThrow(new DataIntegrityViolationException(
                "Unique index or primary key violation: \"PUBLIC.UK_INSCRICAO_EVENTO_EMAIL_INDEX_C\""));

        assertThatThrownBy(() -> servico.inscrever(evento, "Ana", "ana@example.com", null, null, null))
                .isInstanceOf(ServicoDeInscricoes.InscricaoRecusada.class)
                .hasMessage("Este e-mail já possui inscrição neste evento.");
    }

    @Test
    void outraViolacaoDoBancoNaoViraRecusa() {
        when(repositorio.countByEventoId(4L)).thenReturn(0L);
        when(gerador.gerar()).thenReturn("ABC234");
        DataIntegrityViolationException violacao =
                new DataIntegrityViolationException("violação de uk_inscricao_codigo");
        when(repositorio.saveAndFlush(any(Inscricao.class))).thenThrow(violacao);

        // Falha técnica não pode ser apresentada ao participante como regra.
        assertThatThrownBy(() -> servico.inscrever(evento, "Ana", "ana@example.com", null, null, null))
                .isSameAs(violacao);
    }

    @Test
    void recusaQuandoCapacidadeEsgotada() {
        when(repositorio.countByEventoId(4L)).thenReturn(2L);

        assertThatThrownBy(() -> servico.inscrever(evento, "Ana", "ana@example.com", null, null, null))
                .isInstanceOf(ServicoDeInscricoes.InscricaoRecusada.class)
                .hasMessage("As vagas para este evento se esgotaram.");
        verifyNoInteractions(gerador);
        verify(repositorio, never()).saveAndFlush(any());
    }

    @Test
    void recusaEmailDuplicado() {
        when(repositorio.countByEventoId(4L)).thenReturn(0L);
        when(repositorio.existsByEventoIdAndEmailIgnoreCase(4L, "ana@example.com")).thenReturn(true);

        assertThatThrownBy(() -> servico.inscrever(evento, "Ana", "ana@example.com", null, null, null))
                .isInstanceOf(ServicoDeInscricoes.InscricaoRecusada.class)
                .hasMessage("Este e-mail já possui inscrição neste evento.");
        verifyNoInteractions(gerador);
    }

    @Test
    void consultaListagemEContagem() {
        Inscricao inscricao = mock(Inscricao.class);
        when(repositorio.findByEventoIdOrderByNomeAsc(4L)).thenReturn(List.of(inscricao));
        when(repositorio.countByEventoId(4L)).thenReturn(1L);

        assertThat(servico.listarDoEvento(4L)).containsExactly(inscricao);
        assertThat(servico.contarDoEvento(4L)).isEqualTo(1L);
    }

    @Test
    void confirmacaoExigeQueOCodigoSejaDoEventoDoLink() {
        Inscricao inscricao = mock(Inscricao.class);
        when(evento.getIdentificadorPublico()).thenReturn("encontro-de-marco");
        when(inscricao.getEvento()).thenReturn(evento);
        when(repositorio.buscarPorCodigoComEvento("ABC234")).thenReturn(Optional.of(inscricao));
        when(repositorio.buscarPorCodigoComEvento("ZZZ999")).thenReturn(Optional.empty());

        assertThat(servico.confirmacao("encontro-de-marco", "ABC234")).isSameAs(inscricao);
        // Código existente, mas de outro evento: responde como se não existisse.
        assertThatThrownBy(() -> servico.confirmacao("outro-evento", "ABC234"))
                .isInstanceOf(NaoEncontrado.class);
        assertThatThrownBy(() -> servico.confirmacao("encontro-de-marco", "ZZZ999"))
                .isInstanceOf(NaoEncontrado.class);
    }
}

