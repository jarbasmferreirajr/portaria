package br.com.portaria.email;

import br.com.portaria.email.PropriedadesDeEmail.Modo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * A escolha do enviador pelas propriedades portaria.email.*, sem subir a
 * aplicação inteira: o ApplicationContextRunner monta só ConfiguracaoDeEmail,
 * e cada teste dura milissegundos.
 */
class ConfiguracaoDeEmailTest {

    private final ApplicationContextRunner contexto = new ApplicationContextRunner()
            .withUserConfiguration(ConfiguracaoDeEmail.class);

    @Test
    @DisplayName("sem nenhuma propriedade, o modo é log e o remetente é o padrão")
    void padraoEhLog() {
        contexto.run(ctx -> {
            assertThat(ctx).hasNotFailed().hasSingleBean(EnviadorDeEmail.class);
            PropriedadesDeEmail propriedades = ctx.getBean(PropriedadesDeEmail.class);
            assertThat(propriedades.modo()).isEqualTo(Modo.LOG);
            assertThat(propriedades.remetente()).isEqualTo("nao-responda@portaria.local");
        });
    }

    @Test
    @DisplayName("no modo smtp, a mensagem sai pelo servidor com o remetente configurado")
    void smtpUsaOServidorEORemetente() {
        JavaMailSender servidor = mock(JavaMailSender.class);
        contexto.withBean(JavaMailSender.class, () -> servidor)
                .withPropertyValues("portaria.email.modo=smtp",
                                    "portaria.email.remetente=eventos@motoclube.com.br")
                .run(ctx -> {
                    ctx.getBean(EnviadorDeEmail.class).enviar("ana@exemplo.com", "Assunto", "Corpo");

                    ArgumentCaptor<SimpleMailMessage> enviada = ArgumentCaptor.forClass(SimpleMailMessage.class);
                    verify(servidor).send(enviada.capture());
                    assertThat(enviada.getValue().getFrom()).isEqualTo("eventos@motoclube.com.br");
                    assertThat(enviada.getValue().getTo()).containsExactly("ana@exemplo.com");
                });
    }

    @Test
    @DisplayName("modo smtp sem servidor configurado impede a subida e diz o que falta")
    void smtpSemServidorNaoSobe() {
        contexto.withPropertyValues("portaria.email.modo=smtp")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).rootCause()
                            .hasMessageContaining("spring.mail.host");
                });
    }

    @Test
    @DisplayName("modo digitado errado impede a subida e aponta a propriedade")
    void modoDesconhecidoNaoSobe() {
        contexto.withPropertyValues("portaria.email.modo=correio")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(ctx.getStartupFailure()).hasStackTraceContaining("portaria.email.modo");
                });
    }
}
