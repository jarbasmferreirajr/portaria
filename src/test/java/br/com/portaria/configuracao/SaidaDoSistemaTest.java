package br.com.portaria.configuracao;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/**
 * Sair do sistema só por POST, com o token CSRF.
 *
 * Se GET /logout deslogasse, qualquer página da internet poderia derrubar a
 * sessão de quem a abrisse, com um link ou uma imagem apontando para o
 * endereço. No portão, isso tiraria o operador do painel no meio da fila.
 */
@SpringBootTest
@ActiveProfiles("test")
class SaidaDoSistemaTest {

    @Autowired private WebApplicationContext contexto;

    @Test
    @DisplayName("GET /logout não encerra a sessão")
    void getNaoDesloga() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        var resposta = mvc.perform(get("/logout").with(user("operador@exemplo.com"))).andReturn();

        assertThat(resposta.getResponse().getRedirectedUrl()).isNotEqualTo("/login?saiu");
    }

    @Test
    @DisplayName("POST /logout com CSRF encerra a sessão e volta para a entrada")
    void postDesloga() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        mvc.perform(post("/logout").with(user("operador@exemplo.com")).with(csrf()))
                .andExpect(redirectedUrl("/login?saiu"));
    }
}
