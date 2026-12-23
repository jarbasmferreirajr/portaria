package br.com.portaria.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Escolhe como as mensagens saem do sistema, conforme portaria.email.modo:
 *
 *   log  (padrão) -- escreve a mensagem no log da aplicação. Zero configuração,
 *                    zero rede. É o modo do desenvolvimento e da apresentação.
 *   smtp          -- envia de verdade, por um servidor SMTP. Aponte-o para um
 *                    Mailpit local (docker run -p 1025:1025 -p 8025:8025
 *                    axllent/mailpit) para ver o e-mail chegando sem internet,
 *                    ou para o servidor real em produção.
 *
 * A propriedade é explícita de propósito: deixar o comportamento depender da
 * simples presença de uma configuração de SMTP tornaria difícil saber, olhando
 * o projeto, qual caminho está ativo.
 *
 * A escolha fica num único @Bean, e não em dois @ConditionalOnProperty, para o
 * valor passar pelo enum de PropriedadesDeEmail. Um modo digitado errado impede
 * a subida com uma mensagem que aponta a propriedade e os valores aceitos; com
 * as condições, a aplicação só reclamaria de não achar nenhum EnviadorDeEmail,
 * sem dizer onde está o erro.
 *
 * @EnableAsync liga a entrega em segundo plano da CaixaDeSaida. Fica aqui, e
 * não na classe principal, porque o e-mail é o único uso de @Async no projeto:
 * quem procurar por que ela existe encontra o motivo ao lado.
 */
@Configuration
@EnableAsync
@EnableConfigurationProperties(PropriedadesDeEmail.class)
public class ConfiguracaoDeEmail {

    private static final Logger log = LoggerFactory.getLogger(ConfiguracaoDeEmail.class);

    @Bean
    public EnviadorDeEmail enviadorDeEmail(PropriedadesDeEmail propriedades,
                                           ObjectProvider<JavaMailSender> servidores) {
        return switch (propriedades.modo()) {
            case LOG -> porLog();
            case SMTP -> porSmtp(servidores.getIfAvailable(), propriedades.remetente());
        };
    }

    private static EnviadorDeEmail porSmtp(JavaMailSender servidor, String de) {
        if (servidor == null) {
            throw new IllegalStateException(
                    "portaria.email.modo=smtp exige um servidor SMTP: configure spring.mail.host");
        }
        return (destinatario, assunto, corpo) -> {
            SimpleMailMessage mensagem = new SimpleMailMessage();
            mensagem.setFrom(de);
            mensagem.setTo(destinatario);
            mensagem.setSubject(assunto);
            mensagem.setText(corpo);
            servidor.send(mensagem);
            log.info("E-mail enviado para {} com o assunto \"{}\"", destinatario, assunto);
        };
    }

    private static EnviadorDeEmail porLog() {
        return (destinatario, assunto, corpo) ->
                log.info("""

                        ===================== E-MAIL (modo log) =====================
                        Para....: {}
                        Assunto.: {}

                        {}
                        =============================================================
                        """, destinatario, assunto, corpo);
    }
}
