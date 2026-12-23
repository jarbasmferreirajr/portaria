package br.com.portaria.email;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * As propriedades portaria.email.*, lidas do application.properties ou do
 * ambiente (PORTARIA_EMAIL_MODO, por exemplo).
 *
 * O spring-boot-configuration-processor lê este record na compilação e gera a
 * descrição e o autocompletar que a IDE mostra nos arquivos .properties.
 *
 * @param modo      como as mensagens saem do sistema: log (padrão) escreve no log
 *                  da aplicação, sem rede; smtp envia de verdade pelo servidor
 *                  configurado em spring.mail.*
 * @param remetente endereço que aparece como remetente quando o modo é smtp
 */
@ConfigurationProperties("portaria.email")
public record PropriedadesDeEmail(
        @DefaultValue("log") Modo modo,
        @DefaultValue("nao-responda@portaria.local") String remetente) {

    public enum Modo {
        /** Escreve a mensagem no log da aplicação. Sem rede. */
        LOG,
        /** Envia de verdade, pelo servidor configurado em spring.mail.*. */
        SMTP
    }
}
