package br.com.portaria.email;

import br.com.portaria.usuario.ServicoDeRecuperacaoDeSenha;
import br.com.portaria.usuario.ServicoDeUsuarios;
import br.com.portaria.usuario.Usuario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * As garantias da entrega de e-mail, com o Spring de verdade: transação,
 * evento e execução em segundo plano são do framework, e um teste com mocks
 * não provaria nenhuma delas.
 *
 * O EnviadorDeEmail é trocado por um mock, para o teste observar a entrega.
 * Como ela acontece em outra linha de execução, as verificações usam
 * timeout(): esperam até a chamada chegar, em vez de conferir na hora.
 */
@SpringBootTest
@ActiveProfiles("test")
class CaixaDeSaidaTest {

    @MockitoBean private EnviadorDeEmail enviador;

    @Autowired private CaixaDeSaida caixaDeSaida;
    @Autowired private ServicoDeRecuperacaoDeSenha recuperacao;
    @Autowired private ServicoDeUsuarios usuarios;
    @Autowired private PlatformTransactionManager gerenciador;

    @Test
    @DisplayName("Transação desfeita não entrega a mensagem")
    void transacaoDesfeitaNaoEntrega() {
        new TransactionTemplate(gerenciador).executeWithoutResult(transacao -> {
            caixaDeSaida.postar("ana@exemplo.com", "Assunto", "Corpo");
            transacao.setRollbackOnly();
        });

        verify(enviador, after(500).never()).enviar(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("A entrega espera o commit e acontece fora da linha de quem postou")
    void entregaDepoisDoCommitEmOutraLinha() {
        AtomicReference<Thread> linhaDaEntrega = new AtomicReference<>();
        doAnswer(chamada -> {
            linhaDaEntrega.set(Thread.currentThread());
            return null;
        }).when(enviador).enviar(anyString(), anyString(), anyString());

        new TransactionTemplate(gerenciador).executeWithoutResult(transacao -> {
            caixaDeSaida.postar("ana@exemplo.com", "Assunto", "Corpo");
            // Ainda dentro da transação: nada pode ter saído.
            verifyNoInteractions(enviador);
        });

        verify(enviador, timeout(2000)).enviar("ana@exemplo.com", "Assunto", "Corpo");
        assertThat(linhaDaEntrega.get()).isNotSameAs(Thread.currentThread());
    }

    @Test
    @DisplayName("SMTP fora do ar não vira erro para quem pediu a recuperação")
    void falhaDoSmtpNaoChegaAQuemPediu() {
        String email = "conta+" + System.nanoTime() + "@exemplo.com";
        usuarios.criar("Conta de Teste", email, "senha-de-teste-123", Usuario.PAPEL_ORGANIZADOR);
        doThrow(new IllegalStateException("SMTP indisponível"))
                .when(enviador).enviar(anyString(), anyString(), anyString());

        // Antes, este pedido respondia 500 só para e-mails com conta, e com
        // isso revelava quais tinham. Agora responde igual aos outros.
        assertThatCode(() -> recuperacao.solicitar(email, "http://localhost:8080"))
                .doesNotThrowAnyException();

        // A tentativa aconteceu, e a falha ficou na CaixaDeSaida.
        verify(enviador, timeout(2000)).enviar(eq(email), anyString(), anyString());
    }
}
