package br.com.portaria.usuario;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.RepositorioDeEventos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Regras da equipe de organização do evento.
 *
 * O que estes testes protegem é a confiabilidade da coluna registrado_por do
 * check-in, que exige conta própria por pessoa, e a garantia de que um evento
 * nunca fica sem organizador.
 */
class ServicoDaEquipeTest {

    private static final String URL = "http://localhost:8080";

    private RepositorioDaEquipe equipe;
    private RepositorioDeEventos eventos;
    private RepositorioDeUsuarios usuarios;
    private ServicoDeUsuarios servicoDeUsuarios;
    private ServicoDeRecuperacaoDeSenha convites;
    private ServicoDaEquipe servico;

    private Evento evento;
    private Evento eventoPersistido;

    @BeforeEach
    void preparar() {
        equipe = mock(RepositorioDaEquipe.class);
        eventos = mock(RepositorioDeEventos.class);
        usuarios = mock(RepositorioDeUsuarios.class);
        servicoDeUsuarios = mock(ServicoDeUsuarios.class);
        convites = mock(ServicoDeRecuperacaoDeSenha.class);
        servico = new ServicoDaEquipe(equipe, eventos, usuarios, servicoDeUsuarios, convites);

        evento = new Evento("Encontro", null, "Patio", LocalDateTime.now(),
                LocalDateTime.now().plusHours(8), 300, "encontro");

        // Um evento recém-construído tem id nulo; só quem veio do banco tem id.
        // Os cenários de reenvio e remoção partem de um membro já gravado, então
        // o evento precisa representar um evento JÁ PERSISTIDO.
        eventoPersistido = mock(Evento.class);
        when(eventoPersistido.getId()).thenReturn(1L);
        when(eventoPersistido.getNome()).thenReturn("Encontro");
        // Toda alteração da equipe trava o evento. O evento recém-construído tem
        // id nulo, então a regra geral vem antes da específica do id 1.
        when(eventos.travar(any())).thenReturn(Optional.of(evento));
        when(eventos.travar(1L)).thenReturn(Optional.of(eventoPersistido));
    }

    @Test
    @DisplayName("Pessoa nova ganha conta própria e recebe convite para definir a senha")
    void pessoaNovaRecebeContaEConvite() {
        when(usuarios.findByEmail("porteiro@exemplo.com")).thenReturn(Optional.empty());
        Usuario criado = new Usuario("Porteiro", "porteiro@exemplo.com", "hash");
        criado.aguardarDefinicaoDeAcesso();
        when(servicoDeUsuarios.criarAguardandoConvite("Porteiro", "porteiro@exemplo.com")).thenReturn(criado);

        var resultado = servico.incluir(evento, "Porteiro", "Porteiro@Exemplo.com",
                PapelNaEquipe.COLABORADOR, "Portaria", URL);

        assertThat(resultado).isEqualTo(ServicoDaEquipe.Resultado.CONVIDADO);
        verify(equipe).save(any(MembroDaEquipe.class));
        verify(convites).convidar(criado, "Encontro", false, URL);
    }

    @Test
    @DisplayName("Organizador convidado recebe o convite com o papel de organizador")
    void organizadorNovoRecebeConviteDeOrganizador() {
        when(usuarios.findByEmail("vice@motoclube.com")).thenReturn(Optional.empty());
        Usuario criado = new Usuario("Vice", "vice@motoclube.com", "hash");
        criado.aguardarDefinicaoDeAcesso();
        when(servicoDeUsuarios.criarAguardandoConvite("Vice", "vice@motoclube.com")).thenReturn(criado);

        servico.incluir(evento, "Vice", "vice@motoclube.com", PapelNaEquipe.ORGANIZADOR, null, URL);

        verify(convites).convidar(criado, "Encontro", true, URL);
    }

    @Test
    @DisplayName("Quem já tem conta é apenas incluído, sem conta nova nem convite")
    void pessoaExistenteApenasVinculada() {
        // Conta nasce com acesso definido: entrou no sistema por outro caminho.
        Usuario jaExiste = new Usuario("Ana", "ana@exemplo.com", "hash");
        when(usuarios.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(jaExiste));
        when(equipe.existsByEventoIdAndUsuarioId(any(), any())).thenReturn(false);

        var resultado = servico.incluir(evento, "Ana", "ana@exemplo.com",
                PapelNaEquipe.COLABORADOR, "Apoio", URL);

        assertThat(resultado).isEqualTo(ServicoDaEquipe.Resultado.VINCULADO);
        verify(servicoDeUsuarios, never()).criarAguardandoConvite(anyString(), anyString());
        verify(convites, never()).convidar(any(), anyString(), anyBoolean(), anyString());
    }

    @Test
    @DisplayName("A mesma pessoa não entra duas vezes na equipe do mesmo evento")
    void recusaMembroRepetido() {
        Usuario jaExiste = new Usuario("Ana", "ana@exemplo.com", "hash");
        when(usuarios.findByEmail("ana@exemplo.com")).thenReturn(Optional.of(jaExiste));
        when(equipe.existsByEventoIdAndUsuarioId(any(), any())).thenReturn(true);

        assertThatThrownBy(() -> servico.incluir(evento, "Ana", "ana@exemplo.com",
                PapelNaEquipe.ORGANIZADOR, "Apoio", URL))
                .isInstanceOf(ServicoDaEquipe.InclusaoRecusada.class)
                .hasMessageContaining("já está na equipe");

        verify(equipe, never()).save(any(MembroDaEquipe.class));
    }

    @Test
    @DisplayName("Quem foi removido sem nunca ter definido a senha recebe convite ao voltar")
    void reinclusaoSemAcessoDefinidoConvidaDeNovo() {
        // A conta ficou da inclusão anterior, mas a pessoa nunca abriu o link.
        Usuario semAcesso = new Usuario("Porteiro", "porteiro@exemplo.com", "hash-aleatorio");
        semAcesso.aguardarDefinicaoDeAcesso();
        when(usuarios.findByEmail("porteiro@exemplo.com")).thenReturn(Optional.of(semAcesso));
        when(equipe.existsByEventoIdAndUsuarioId(any(), any())).thenReturn(false);

        var resultado = servico.incluir(evento, "Porteiro", "porteiro@exemplo.com",
                PapelNaEquipe.COLABORADOR, "Portaria", URL);

        // Existir conta não basta: sem acesso definido, a pessoa precisa do link.
        assertThat(resultado).isEqualTo(ServicoDaEquipe.Resultado.CONVIDADO);
        verify(convites).convidar(semAcesso, "Encontro", false, URL);
    }

    @Test
    @DisplayName("Reenviar convite para quem já tem senha é recusado, com orientação")
    void naoReenviaConviteParaQuemJaEntra() {
        Usuario comAcesso = new Usuario("Ana", "ana@exemplo.com", "hash");
        MembroDaEquipe membro = new MembroDaEquipe(eventoPersistido, comAcesso, PapelNaEquipe.COLABORADOR, "Portaria");
        when(equipe.buscarNoEvento(1L, 5L)).thenReturn(Optional.of(membro));

        assertThatThrownBy(() -> servico.reenviarConvite(1L, 5L, URL))
                .isInstanceOf(ServicoDaEquipe.InclusaoRecusada.class)
                .hasMessageContaining("Esqueci minha senha");

        verify(convites, never()).convidar(any(), anyString(), anyBoolean(), anyString());
    }

    @Test
    @DisplayName("O último organizador não pode ser removido: o evento ficaria sem ninguém")
    void naoRemoveOUltimoOrganizador() {
        Usuario lider = new Usuario("Líder", "lider@motoclube.com", "hash");
        MembroDaEquipe membro = new MembroDaEquipe(eventoPersistido, lider, PapelNaEquipe.ORGANIZADOR, null);
        when(equipe.buscarNoEvento(1L, 5L)).thenReturn(Optional.of(membro));
        when(equipe.countByEventoIdAndPapel(1L, PapelNaEquipe.ORGANIZADOR)).thenReturn(1L);

        assertThatThrownBy(() -> servico.remover(1L, 5L))
                .isInstanceOf(ServicoDaEquipe.InclusaoRecusada.class)
                .hasMessageContaining("pelo menos um organizador");

        verify(equipe, never()).delete(any(MembroDaEquipe.class));
    }

    @Test
    @DisplayName("Com outro organizador na equipe, um organizador pode sair")
    void removeOrganizadorQuandoHaOutro() {
        Usuario vice = new Usuario("Vice", "vice@motoclube.com", "hash");
        MembroDaEquipe membro = new MembroDaEquipe(eventoPersistido, vice, PapelNaEquipe.ORGANIZADOR, null);
        when(equipe.buscarNoEvento(1L, 5L)).thenReturn(Optional.of(membro));
        when(equipe.countByEventoIdAndPapel(1L, PapelNaEquipe.ORGANIZADOR)).thenReturn(2L);

        assertThat(servico.remover(1L, 5L)).isEqualTo("vice@motoclube.com");
        verify(equipe).delete(membro);
    }

    /** Pessoa com id, como se viesse do banco: a cópia compara pessoas pelo id. */
    private Usuario pessoaGravada(long id, boolean acessoDefinido) {
        Usuario pessoa = mock(Usuario.class);
        when(pessoa.getId()).thenReturn(id);
        when(pessoa.isAcessoDefinido()).thenReturn(acessoDefinido);
        return pessoa;
    }

    @Test
    @DisplayName("Copiar equipe traz papel e função, pula quem já está e convida quem não tem senha")
    void copiaEquipeDeOutroEvento() {
        Evento origem = mock(Evento.class);
        Usuario lider = pessoaGravada(10L, true);
        Usuario porteiro = pessoaGravada(11L, true);
        Usuario novato = pessoaGravada(12L, false);
        when(equipe.temPapel(7L, "lider@motoclube.com", PapelNaEquipe.ORGANIZADOR)).thenReturn(true);
        when(equipe.listarPorEvento(7L)).thenReturn(List.of(
                new MembroDaEquipe(origem, lider, PapelNaEquipe.ORGANIZADOR, null),
                new MembroDaEquipe(origem, porteiro, PapelNaEquipe.COLABORADOR, "Portaria"),
                new MembroDaEquipe(origem, novato, PapelNaEquipe.COLABORADOR, "Kit")));
        // Quem copia já está no destino: foi quem criou o evento.
        when(equipe.existsByEventoIdAndUsuarioId(1L, 10L)).thenReturn(true);

        var resultado = servico.copiar(eventoPersistido, 7L, "Lider@Motoclube.com", URL);

        assertThat(resultado).isEqualTo(new ServicoDaEquipe.ResultadoDaCopia(2, 1, 1));
        verify(equipe, times(2)).save(any(MembroDaEquipe.class));
        verify(convites).convidar(novato, "Encontro", false, URL);
        verify(convites, never()).convidar(eq(porteiro), anyString(), anyBoolean(), anyString());
    }

    @Test
    @DisplayName("Não se copia a equipe de um evento que você não organiza")
    void naoCopiaEquipeAlheia() {
        when(equipe.temPapel(7L, "intruso@motoclube.com", PapelNaEquipe.ORGANIZADOR)).thenReturn(false);

        assertThatThrownBy(() -> servico.copiar(eventoPersistido, 7L, "intruso@motoclube.com", URL))
                .isInstanceOf(ServicoDaEquipe.InclusaoRecusada.class)
                .hasMessageContaining("que você organiza");

        verify(equipe, never()).listarPorEvento(any());
        verify(equipe, never()).save(any(MembroDaEquipe.class));
    }

    @Test
    @DisplayName("Copiar a equipe do próprio evento para ele mesmo é recusado")
    void naoCopiaDoProprioEvento() {
        assertThatThrownBy(() -> servico.copiar(eventoPersistido, 1L, "lider@motoclube.com", URL))
                .isInstanceOf(ServicoDaEquipe.InclusaoRecusada.class);
        verify(equipe, never()).save(any(MembroDaEquipe.class));
    }

    @Test
    @DisplayName("Membro de outro evento não é encontrado pelo id da URL deste")
    void membroDeOutroEventoNaoEhRemovido() {
        when(equipe.buscarNoEvento(1L, 99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servico.remover(1L, 99L))
                .isInstanceOf(ServicoDaEquipe.InclusaoRecusada.class);
        verify(equipe, never()).delete(any(MembroDaEquipe.class));
    }

    @Test
    @DisplayName("A remoção trava o evento antes de contar os organizadores")
    void remocaoTravaOEventoAntesDeContar() {
        Usuario vice = new Usuario("Vice", "vice@motoclube.com", "hash");
        MembroDaEquipe membro = new MembroDaEquipe(eventoPersistido, vice, PapelNaEquipe.ORGANIZADOR, null);
        when(equipe.buscarNoEvento(1L, 5L)).thenReturn(Optional.of(membro));
        when(equipe.countByEventoIdAndPapel(1L, PapelNaEquipe.ORGANIZADOR)).thenReturn(2L);

        servico.remover(1L, 5L);

        // Contar antes de travar deixaria dois organizadores removendo um ao
        // outro passarem juntos pela contagem.
        InOrder ordem = inOrder(eventos, equipe);
        ordem.verify(eventos).travar(1L);
        ordem.verify(equipe).countByEventoIdAndPapel(1L, PapelNaEquipe.ORGANIZADOR);
    }

    @Test
    @DisplayName("A inclusão trava o evento antes de conferir se a pessoa já está na equipe")
    void inclusaoTravaOEventoAntesDeConferir() {
        Usuario existente = new Usuario("Vice", "vice@motoclube.com", "hash");
        when(usuarios.findByEmail("vice@motoclube.com")).thenReturn(Optional.of(existente));

        servico.incluir(eventoPersistido, "Vice", "vice@motoclube.com", PapelNaEquipe.ORGANIZADOR, null, URL);

        InOrder ordem = inOrder(eventos, equipe);
        ordem.verify(eventos).travar(1L);
        ordem.verify(equipe).existsByEventoIdAndUsuarioId(eq(1L), any());
    }

    @Test
    @DisplayName("Colaborador vira organizador sem sair da equipe, com a mesma função")
    void promoveColaborador() {
        Usuario porteiro = new Usuario("Porteiro", "porteiro@exemplo.com", "hash");
        MembroDaEquipe membro = new MembroDaEquipe(eventoPersistido, porteiro, PapelNaEquipe.COLABORADOR, "Portaria");
        when(equipe.buscarNoEvento(1L, 5L)).thenReturn(Optional.of(membro));

        var mudanca = servico.mudarPapel(1L, 5L, PapelNaEquipe.ORGANIZADOR);

        assertThat(membro.getPapel()).isEqualTo(PapelNaEquipe.ORGANIZADOR);
        assertThat(membro.getFuncao()).isEqualTo("Portaria");
        assertThat(mudanca).isEqualTo(new ServicoDaEquipe.MudancaDePapel(
                "Porteiro", "porteiro@exemplo.com", PapelNaEquipe.ORGANIZADOR));
        verify(equipe, never()).delete(any(MembroDaEquipe.class));
        verify(convites, never()).convidar(any(), anyString(), anyBoolean(), anyString());
    }

    @Test
    @DisplayName("O único organizador não pode virar colaborador: o evento ficaria sem ninguém")
    void naoRebaixaOUltimoOrganizador() {
        Usuario lider = new Usuario("Líder", "lider@motoclube.com", "hash");
        MembroDaEquipe membro = new MembroDaEquipe(eventoPersistido, lider, PapelNaEquipe.ORGANIZADOR, null);
        when(equipe.buscarNoEvento(1L, 5L)).thenReturn(Optional.of(membro));
        when(equipe.countByEventoIdAndPapel(1L, PapelNaEquipe.ORGANIZADOR)).thenReturn(1L);

        assertThatThrownBy(() -> servico.mudarPapel(1L, 5L, PapelNaEquipe.COLABORADOR))
                .isInstanceOf(ServicoDaEquipe.InclusaoRecusada.class)
                .hasMessageContaining("pelo menos um organizador");
        assertThat(membro.getPapel()).isEqualTo(PapelNaEquipe.ORGANIZADOR);
    }

    @Test
    @DisplayName("Com outro organizador na equipe, um organizador pode virar colaborador")
    void rebaixaOrganizadorQuandoHaOutro() {
        Usuario vice = new Usuario("Vice", "vice@motoclube.com", "hash");
        MembroDaEquipe membro = new MembroDaEquipe(eventoPersistido, vice, PapelNaEquipe.ORGANIZADOR, "Financeiro");
        when(equipe.buscarNoEvento(1L, 5L)).thenReturn(Optional.of(membro));
        when(equipe.countByEventoIdAndPapel(1L, PapelNaEquipe.ORGANIZADOR)).thenReturn(2L);

        servico.mudarPapel(1L, 5L, PapelNaEquipe.COLABORADOR);

        assertThat(membro.getPapel()).isEqualTo(PapelNaEquipe.COLABORADOR);
        assertThat(membro.getFuncao()).isEqualTo("Financeiro");
    }
}
