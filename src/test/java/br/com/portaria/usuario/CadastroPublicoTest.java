package br.com.portaria.usuario;

import br.com.portaria.email.EnviadorDeEmail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * O cadastro público pela rota de verdade, sem login.
 *
 * O EnviadorDeEmail é o mesmo mock de CaixaDeSaidaTest, e por isso as duas
 * classes compartilham o contexto do Spring em vez de subir um terceiro.
 */
@SpringBootTest
@ActiveProfiles("test")
class CadastroPublicoTest {

    @MockitoBean private EnviadorDeEmail enviador;

    @Autowired private WebApplicationContext contexto;
    @Autowired private RepositorioDeUsuarios usuarios;
    @Autowired private ServicoDeUsuarios servicoDeUsuarios;

    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    @Test
    @DisplayName("A tela de cadastro abre sem login")
    void telaAbreSemLogin() throws Exception {
        mvc.perform(get("/cadastro"))
                .andExpect(status().isOk())
                .andExpect(view().name("conta/cadastro"));
    }

    @Test
    @DisplayName("E-mail novo: conta aguardando confirmação e link para definir a senha")
    void emailNovoRecebeLink() throws Exception {
        String email = "novo+" + System.nanoTime() + "@motoclube.com";

        mvc.perform(post("/cadastro").param("nome", "Líder Novo").param("email", email).with(csrf()))
                .andExpect(redirectedUrl("/cadastro?enviado"));

        verify(enviador, timeout(3000)).enviar(eq(email), eq("Portaria - confirme seu cadastro"),
                contains("/redefinir-senha?token="));
        Usuario criada = usuarios.findByEmail(email).orElseThrow();
        // A conta existe, mas só dá acesso depois que a pessoa definir a senha.
        assertThat(criada.isAcessoDefinido()).isFalse();
    }

    @Test
    @DisplayName("E-mail que já tem conta: mesma resposta na tela, aviso só no e-mail")
    void emailExistenteTemAMesmaResposta() throws Exception {
        String email = "antigo+" + System.nanoTime() + "@motoclube.com";
        servicoDeUsuarios.criar("Líder Antigo", email, "senha-de-teste-123");
        long contasAntes = usuarios.count();

        mvc.perform(post("/cadastro").param("nome", "Outra Pessoa").param("email", email).with(csrf()))
                .andExpect(redirectedUrl("/cadastro?enviado"));

        verify(enviador, timeout(3000)).enviar(eq(email), eq("Portaria - voce ja tem conta"), anyString());
        assertThat(usuarios.count()).isEqualTo(contasAntes);
        assertThat(usuarios.findByEmail(email).orElseThrow().getNome()).isEqualTo("Líder Antigo");
    }

    @Test
    @DisplayName("Formulário inválido volta com os erros, sem cadastrar nem enviar nada")
    void formularioInvalidoNaoCadastra() throws Exception {
        mvc.perform(post("/cadastro").param("nome", "").param("email", "nao-e-email").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("conta/cadastro"));

        verify(enviador, after(300).never()).enviar(anyString(), anyString(), anyString());
    }
}
