package br.com.portaria.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Por onde todo e-mail do sistema sai: quem precisa mandar uma mensagem POSTA
 * aqui, e a entrega acontece depois, em outra linha de execução.
 *
 * Antes desta classe, a recuperação de senha e o convite chamavam o SMTP no
 * meio da transação e da requisição. Isso tinha três efeitos ruins:
 *
 * 1. Quebrava a decisão nº 3 da recuperação de senha. Para um e-mail com
 *    conta, a resposta esperava o servidor de e-mail; para um sem conta, saía
 *    na hora. A diferença de tempo, e o erro 500 quando o SMTP falhava, só
 *    aconteciam para quem tinha conta, e assim revelavam quem tinha.
 * 2. Uma falha no envio desfazia a transação inteira, junto com o token.
 * 3. A conexão com o banco ficava presa enquanto o SMTP respondia.
 *
 * A entrega agora tem duas regras:
 *
 * - Só depois do COMMIT. Se a transação de quem postou for desfeita, a
 *   mensagem não sai: ninguém recebe um link para um token que não existe.
 *   Postar fora de transação entrega logo, como faz o comprovante de
 *   inscrição, que já é postado depois da gravação.
 * - Em segundo plano, e engolindo a falha. A resposta à pessoa não espera o
 *   SMTP, e um servidor de e-mail fora do ar fica registrado no log em vez de
 *   virar erro na tela. Quem não recebeu pode pedir de novo: a recuperação
 *   aceita um novo pedido, e o convite tem o botão "Reenviar convite".
 *
 * O que fica de fora, de propósito: não há fila persistente. Uma mensagem
 * postada no instante em que a aplicação é derrubada à força se perde. No
 * desligamento normal, a aplicação espera as entregas pendentes terminarem
 * (ver spring.task.execution.shutdown em application.properties).
 */
@Component
public class CaixaDeSaida {

    private static final Logger log = LoggerFactory.getLogger(CaixaDeSaida.class);

    private final ApplicationEventPublisher publicador;
    private final EnviadorDeEmail enviador;

    public CaixaDeSaida(ApplicationEventPublisher publicador, EnviadorDeEmail enviador) {
        this.publicador = publicador;
        this.enviador = enviador;
    }

    /** Uma mensagem postada e ainda não entregue. */
    public record Mensagem(String destinatario, String assunto, String corpo) {
    }

    /** Registra a mensagem para entrega. Volta na hora, sem tocar na rede. */
    public void postar(String destinatario, String assunto, String corpo) {
        publicador.publishEvent(new Mensagem(destinatario, assunto, corpo));
    }

    /**
     * Entrega a mensagem. Quem chama este método é o Spring, depois do commit
     * de quem postou, e nunca o código da aplicação diretamente.
     *
     * fallbackExecution = true: sem transação ativa no momento da postagem,
     * entrega do mesmo jeito, em vez de descartar a mensagem em silêncio.
     */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void entregar(Mensagem mensagem) {
        try {
            enviador.enviar(mensagem.destinatario(), mensagem.assunto(), mensagem.corpo());
        } catch (RuntimeException falha) {
            log.warn("Não foi possível entregar o e-mail \"{}\" para {}: {}",
                    mensagem.assunto(), mensagem.destinatario(), falha.getMessage());
        }
    }
}
