package br.com.portaria.inscricao;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import br.com.portaria.inscricao.ServicoDeInscricoes.InscricaoRecusada;
import br.com.portaria.usuario.ServicoDeUsuarios;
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
 * A última vaga sob concorrência, com o banco de verdade.
 *
 * Várias pessoas enviam o formulário no mesmo instante para um evento quase
 * lotado. Sem a trava no evento, cada requisição contaria os inscritos antes
 * de as outras gravarem, e mais gente que a capacidade entraria. Com a trava,
 * as inscrições passam uma de cada vez e o número final nunca passa do limite.
 *
 * Um mock não provaria nada aqui: quem segura a segunda transação é o banco.
 */
@SpringBootTest
@ActiveProfiles("test")
class CapacidadeConcorrenteTest {

    private static final int CAPACIDADE = 3;
    private static final int PEDIDOS_SIMULTANEOS = 8;

    @Autowired private ServicoDeEventos eventos;
    @Autowired private ServicoDeInscricoes inscricoes;
    @Autowired private ServicoDeUsuarios usuarios;

    @Test
    @DisplayName("Pedidos simultâneos não ultrapassam a capacidade do evento")
    void pedidosSimultaneosRespeitamACapacidade() throws Exception {
        long marca = System.nanoTime();
        String organizador = "organiza+" + marca + "@exemplo.com";
        usuarios.criar("Organizador de Teste", organizador, "senha-de-teste-123");
        Evento evento = eventos.criar("Evento Lotado " + marca, null, "Pátio",
                LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(6),
                CAPACIDADE, organizador);

        // Todas as threads esperam na largada e partem juntas, para os pedidos
        // chegarem ao banco ao mesmo tempo, como no formulário público.
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService fila = Executors.newFixedThreadPool(PEDIDOS_SIMULTANEOS);
        List<Future<Boolean>> resultados = new ArrayList<>();
        for (int i = 0; i < PEDIDOS_SIMULTANEOS; i++) {
            String email = "pessoa" + i + "+" + marca + "@exemplo.com";
            resultados.add(fila.submit(() -> {
                largada.await();
                try {
                    inscricoes.inscrever(evento, "Pessoa", email, null, null, "Gaspar");
                    return true;
                } catch (InscricaoRecusada esgotado) {
                    return false;
                }
            }));
        }
        largada.countDown();

        int aceitas = 0;
        for (Future<Boolean> resultado : resultados) {
            if (resultado.get(30, TimeUnit.SECONDS)) {
                aceitas++;
            }
        }
        fila.shutdown();

        assertThat(aceitas).isEqualTo(CAPACIDADE);
        assertThat(inscricoes.contarDoEvento(evento.getId())).isEqualTo(CAPACIDADE);
    }
}
