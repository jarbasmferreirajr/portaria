package br.com.portaria.configuracao;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import br.com.portaria.usuario.PapelNaEquipe;
import br.com.portaria.usuario.RepositorioDaEquipe;
import br.com.portaria.usuario.RepositorioDeUsuarios;
import br.com.portaria.usuario.ServicoDaEquipe;
import br.com.portaria.usuario.ServicoDeUsuarios;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * O controle de acesso por evento, pelas rotas de verdade.
 *
 * O cenário tem dois motoclubes. O líder do A organiza um evento e pôs um
 * porteiro na equipe. O líder do B tem conta, mas não está nessa equipe. Os
 * testes batem em TODAS as rotas do evento com cada um deles, passando pela
 * cadeia de filtros inteira, e não só pela regra isolada: se alguém criar uma
 * rota nova e ela escapar da proteção, é aqui que aparece.
 *
 * As requisições que devem passar também renderizam as telas, então um erro
 * de template na lista, no evento, na equipe ou no painel quebra este teste.
 */
@SpringBootTest
@ActiveProfiles("test")
class AcessoAosEventosTest {

    private static final String SENHA = "senha-de-teste-123";

    @Autowired private WebApplicationContext contexto;
    @Autowired private ServicoDeUsuarios usuarios;
    @Autowired private ServicoDeEventos eventos;
    @Autowired private ServicoDaEquipe equipe;
    @Autowired private RepositorioDaEquipe membros;
    @Autowired private RepositorioDeUsuarios contas;

    private MockMvc mvc;
    private String liderA;
    private String liderB;
    private String porteiroA;
    private String nomeDoEvento;
    private Long eventoId;

    @BeforeEach
    void prepararCenario() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();

        long n = System.nanoTime();
        liderA = "lider+" + n + "@motoclube-a.com";
        liderB = "lider+" + n + "@motoclube-b.com";
        porteiroA = "porteiro+" + n + "@motoclube-a.com";
        usuarios.criar("Líder do A", liderA, SENHA);
        usuarios.criar("Líder do B", liderB, SENHA);
        usuarios.criar("Porteiro do A", porteiroA, SENHA);

        nomeDoEvento = "Encontro do Motoclube A " + n;
        Evento evento = eventos.criar(nomeDoEvento, null, "Pátio",
                LocalDateTime.now().plusDays(3), null, 100, liderA);
        eventoId = evento.getId();
        equipe.incluir(evento, "Porteiro do A", porteiroA, PapelNaEquipe.COLABORADOR,
                "Portaria", "http://localhost");
    }

    private String rota(String resto) {
        return "/eventos/" + eventoId + resto;
    }

    private void liberado(RequestBuilder requisicao) throws Exception {
        mvc.perform(requisicao).andExpect(status().isOk());
    }

    private void negado(RequestBuilder requisicao) throws Exception {
        mvc.perform(requisicao).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Quem criou o evento é organizador e abre todas as telas dele")
    void organizadorAbreTodasAsTelas() throws Exception {
        liberado(get(rota("")).with(user(liderA)));
        liberado(get(rota("/editar")).with(user(liderA)));
        liberado(get(rota("/equipe")).with(user(liderA)));
        liberado(get(rota("/inscritos.csv")).with(user(liderA)));
        liberado(get(rota("/checkin")).with(user(liderA)));

        mvc.perform(get("/eventos").with(user(liderA)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(nomeDoEvento)));
    }

    @Test
    @DisplayName("Organizador de outra equipe recebe 403 em todas as rotas do evento")
    void outraEquipeNaoEntraEmNada() throws Exception {
        negado(get(rota("")).with(user(liderB)));
        negado(get(rota("/editar")).with(user(liderB)));
        negado(post(rota("/editar")).with(user(liderB)).with(csrf()));
        negado(post(rota("/encerrar")).with(user(liderB)).with(csrf()));
        negado(post(rota("/reabrir")).with(user(liderB)).with(csrf()));
        negado(get(rota("/inscritos.csv")).with(user(liderB)));
        negado(get(rota("/equipe")).with(user(liderB)));
        negado(post(rota("/equipe")).with(user(liderB)).with(csrf()));
        negado(post(rota("/equipe/1/remover")).with(user(liderB)).with(csrf()));
        negado(post(rota("/equipe/1/reenviar-convite")).with(user(liderB)).with(csrf()));
        negado(post(rota("/equipe/1/papel")).param("papel", "ORGANIZADOR").with(user(liderB)).with(csrf()));
        negado(post(rota("/equipe/copiar")).param("origemId", "1").with(user(liderB)).with(csrf()));
        negado(get(rota("/checkin")).with(user(liderB)));
        negado(post(rota("/checkin")).param("codigo", "ABC234").with(user(liderB)).with(csrf()));

        // E o evento nem aparece na lista dele.
        mvc.perform(get("/eventos").with(user(liderB)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(nomeDoEvento))));
    }

    @Test
    @DisplayName("Colaborador opera a portaria e não entra na administração")
    void colaboradorSoNaPortaria() throws Exception {
        liberado(get(rota("/checkin")).with(user(porteiroA)));
        liberado(post(rota("/checkin")).param("codigo", "ZZZ999").with(user(porteiroA)).with(csrf()));

        negado(get(rota("")).with(user(porteiroA)));
        negado(get(rota("/editar")).with(user(porteiroA)));
        negado(post(rota("/encerrar")).with(user(porteiroA)).with(csrf()));
        negado(get(rota("/inscritos.csv")).with(user(porteiroA)));
        negado(get(rota("/equipe")).with(user(porteiroA)));
        // Nem pela porta dos fundos: as ações da equipe também são de organizador.
        // A troca de papel é a que mais importa, porque o colaborador poderia
        // tentar promover a si mesmo.
        negado(post(rota("/equipe")).with(user(porteiroA)).with(csrf()));
        negado(post(rota("/equipe/1/papel")).param("papel", "ORGANIZADOR").with(user(porteiroA)).with(csrf()));
        negado(post(rota("/equipe/1/remover")).with(user(porteiroA)).with(csrf()));
        negado(post(rota("/equipe/copiar")).param("origemId", "1").with(user(porteiroA)).with(csrf()));

        mvc.perform(get("/eventos").with(user(porteiroA)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(nomeDoEvento)));
    }

    @Test
    @DisplayName("O voltar da portaria leva cada papel a uma tela que ele pode abrir")
    void voltarDaPortariaRespeitaOPapel() throws Exception {
        String paginaDoEvento = "href=\"" + rota("") + "\"";

        // Organizador volta à página do evento.
        mvc.perform(get(rota("/checkin")).with(user(liderA)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(paginaDoEvento)));

        // Colaborador volta à lista: a página do evento lhe daria 403.
        mvc.perform(get(rota("/checkin")).with(user(porteiroA)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/eventos\"")))
                .andExpect(content().string(not(containsString(paginaDoEvento))));
    }

    @Test
    @DisplayName("Sem login, qualquer rota do evento leva à tela de entrada")
    void anonimoVaiParaOLogin() throws Exception {
        mvc.perform(get(rota("")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mvc.perform(get(rota("/checkin")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    private boolean estaNaEquipe(Long eventoId, String email) {
        Long pessoaId = contas.findByEmail(email).orElseThrow().getId();
        return membros.existsByEventoIdAndUsuarioId(eventoId, pessoaId);
    }

    @Test
    @DisplayName("O organizador copia a equipe de um evento dele para outro evento dele")
    void copiaEquipeEntreEventosProprios() throws Exception {
        Long setembro = eventos.criar("Encontro de Setembro " + System.nanoTime(), null, "Pátio",
                LocalDateTime.now().plusDays(60), null, 100, liderA).getId();

        mvc.perform(post("/eventos/" + setembro + "/equipe/copiar")
                        .param("origemId", eventoId.toString()).with(user(liderA)).with(csrf()))
                .andExpect(redirectedUrl("/eventos/" + setembro + "/equipe"));

        assertThat(estaNaEquipe(setembro, porteiroA)).isTrue();
    }

    @Test
    @DisplayName("Ninguém copia a equipe de um evento que não organiza, mesmo para o próprio evento")
    void naoCopiaEquipeDeOutroMotoclube() throws Exception {
        // O destino é do líder do B, então o filtro deixa passar. A origem é o
        // evento do A, e é o serviço que precisa barrar.
        Long eventoDoB = eventos.criar("Encontro do Motoclube B " + System.nanoTime(), null, "Galpão",
                LocalDateTime.now().plusDays(30), null, 100, liderB).getId();

        mvc.perform(post("/eventos/" + eventoDoB + "/equipe/copiar")
                        .param("origemId", eventoId.toString()).with(user(liderB)).with(csrf()))
                .andExpect(redirectedUrl("/eventos/" + eventoDoB + "/equipe"));

        assertThat(estaNaEquipe(eventoDoB, porteiroA)).isFalse();
    }

    @Test
    @DisplayName("Evento inexistente e id que não é número respondem igual a evento alheio")
    void naoConfirmaQueOEventoExiste() throws Exception {
        negado(get("/eventos/999999999").with(user(liderA)));
        negado(get("/eventos/abc").with(user(liderA)));
    }
}
