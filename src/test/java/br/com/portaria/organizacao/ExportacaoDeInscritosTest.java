package br.com.portaria.organizacao;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import br.com.portaria.inscricao.ServicoDeInscricoes;
import br.com.portaria.usuario.ServicoDeUsuarios;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A planilha de inscritos não executa o que o participante digitou.
 *
 * O formulário público aceita qualquer texto, e o organizador abre o CSV no
 * Excel ou no LibreOffice. Um campo começando por um caractere de fórmula
 * viraria fórmula na planilha; o apóstrofo na frente faz a planilha mostrar
 * o texto como texto.
 */
@SpringBootTest
@ActiveProfiles("test")
class ExportacaoDeInscritosTest {

    @Autowired private WebApplicationContext contexto;
    @Autowired private ServicoDeUsuarios usuarios;
    @Autowired private ServicoDeEventos eventos;
    @Autowired private ServicoDeInscricoes inscricoes;

    @Test
    @DisplayName("Campos que começam por caractere de fórmula saem neutralizados no CSV")
    void formulasSaemComoTexto() throws Exception {
        long marca = System.nanoTime();
        String organizador = "organiza+" + marca + "@exemplo.com";
        usuarios.criar("Organizador de Teste", organizador, "senha-de-teste-123");
        Evento evento = eventos.criar("Evento do CSV " + marca, null, "Pátio",
                LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(6),
                100, organizador);
        // Motoclube com operador de fórmula; cidade começando por tabulação.
        inscricoes.inscrever(evento, "Ana", "ana+" + marca + "@exemplo.com",
                null, "=1+1", "\t=SOMA(1)");

        MockMvc mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        mvc.perform(get("/eventos/" + evento.getId() + "/inscritos.csv").with(user(organizador)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"'=1+1\"")))
                .andExpect(content().string(containsString("\"'\t=SOMA(1)\"")));
    }
}
