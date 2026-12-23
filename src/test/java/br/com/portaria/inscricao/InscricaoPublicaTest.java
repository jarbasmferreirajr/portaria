package br.com.portaria.inscricao;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import br.com.portaria.usuario.ServicoDeUsuarios;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A tela do formulário público quando a inscrição é recusada no envio.
 *
 * O caso que importa é a última vaga acabar enquanto a pessoa preenchia o
 * formulário, ou mesmo durante o envio. O serviço de inscrições é trocado por um
 * mock para encenar exatamente isso: na primeira contagem ainda há uma vaga, a
 * inscrição é recusada porque outra pessoa ficou com ela, e a página precisa
 * mostrar o estado de agora, e não o de antes da recusa.
 */
@SpringBootTest
@ActiveProfiles("test")
class InscricaoPublicaTest {

    @MockitoBean private ServicoDeInscricoes inscricoes;

    @Autowired private WebApplicationContext contexto;
    @Autowired private ServicoDeEventos eventos;
    @Autowired private ServicoDeUsuarios usuarios;

    @Test
    @DisplayName("Recusa por vagas esgotadas mostra a tela de esgotado, e não a vaga que já acabou")
    void recusaMostraOEstadoAtual() throws Exception {
        long marca = System.nanoTime();
        String organizador = "organiza+" + marca + "@exemplo.com";
        usuarios.criar("Organizador de Teste", organizador, "senha-de-teste-123");
        Evento evento = eventos.criar("Evento de Uma Vaga " + marca, null, "Pátio",
                LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(6),
                1, organizador);

        // Antes do envio, a vaga existe; depois da recusa, ela já foi ocupada.
        when(inscricoes.contarDoEvento(anyLong())).thenReturn(0L, 1L);
        when(inscricoes.inscrever(any(), anyString(), anyString(), any(), any(), any()))
                .thenThrow(new ServicoDeInscricoes.InscricaoRecusada("As vagas para este evento se esgotaram."));

        MockMvc mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        mvc.perform(post("/e/" + evento.getIdentificadorPublico())
                        .param("nome", "Ana")
                        .param("email", "ana+" + marca + "@exemplo.com")
                        .param("cidade", "Gaspar")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vagas esgotadas")))
                .andExpect(content().string(not(containsString("vagas restantes"))));
    }
}
