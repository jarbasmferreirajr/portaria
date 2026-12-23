package br.com.portaria.usuario;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A mesma pessoa incluída várias vezes ao mesmo tempo na equipe, com o banco
 * de verdade.
 *
 * É o organizador que clica duas vezes em "Enviar convite", ou dois
 * organizadores incluindo a mesma pessoa. Sem a trava no evento, as inclusões
 * passariam juntas pela conferência de "já está na equipe", e a restrição única
 * do banco barraria as excedentes como erro 500. Com a trava, uma entra e as
 * outras recebem a recusa normal.
 */
@SpringBootTest
@ActiveProfiles("test")
class EquipeConcorrenteTest {

    private static final int PEDIDOS_SIMULTANEOS = 4;

    @Autowired private ServicoDeEventos eventos;
    @Autowired private ServicoDaEquipe equipe;
    @Autowired private ServicoDeUsuarios usuarios;

    @Test
    @DisplayName("Inclusões simultâneas da mesma pessoa: uma entra, as outras são recusadas sem erro")
    void inclusoesSimultaneasDaMesmaPessoa() throws Exception {
        long marca = System.nanoTime();
        String organizador = "organiza+" + marca + "@exemplo.com";
        usuarios.criar("Organizador de Teste", organizador, "senha-de-teste-123");
        Evento evento = eventos.criar("Evento da Equipe " + marca, null, "Pátio",
                LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(6),
                100, organizador);
        String porteiro = "porteiro+" + marca + "@exemplo.com";

        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService fila = Executors.newFixedThreadPool(PEDIDOS_SIMULTANEOS);
        List<Future<Boolean>> resultados = new ArrayList<>();
        for (int i = 0; i < PEDIDOS_SIMULTANEOS; i++) {
            resultados.add(fila.submit(() -> {
                largada.await();
                try {
                    equipe.incluir(evento, "Porteiro", porteiro, PapelNaEquipe.COLABORADOR,
                            "Portaria", "http://localhost:8080");
                    return true;
                } catch (ServicoDaEquipe.InclusaoRecusada jaEsta) {
                    return false;
                }
            }));
        }
        largada.countDown();

        // Qualquer outra exceção, como a violação da restrição única, sai aqui
        // como ExecutionException e reprova o teste.
        int incluidas = 0;
        for (Future<Boolean> resultado : resultados) {
            if (resultado.get(30, TimeUnit.SECONDS)) {
                incluidas++;
            }
        }
        fila.shutdown();

        assertThat(incluidas).isEqualTo(1);
        assertThat(equipe.listar(evento.getId()))
                .filteredOn(membro -> membro.getUsuario().getEmail().equals(porteiro))
                .hasSize(1);
    }
}
