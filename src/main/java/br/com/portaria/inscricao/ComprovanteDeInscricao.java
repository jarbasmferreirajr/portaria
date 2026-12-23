package br.com.portaria.inscricao;

import br.com.portaria.email.CaixaDeSaida;
import br.com.portaria.evento.Evento;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;

/**
 * Envia ao participante, por e-mail, o código que ele vai apresentar na portaria.
 *
 * Duas decisões que valem explicação:
 *
 * 1. NÃO participa da transação da inscrição. É chamado depois que a inscrição
 *    já está gravada, nunca dentro dela. Se o envio fosse parte da transação,
 *    uma falha no envio desfaria uma inscrição perfeitamente válida.
 *
 * 2. NÃO espera a entrega, e uma falha não chega ao participante. A mensagem
 *    vai para a CaixaDeSaida, que entrega em segundo plano e registra a falha
 *    no log. A tela de confirmação já mostra o código, e o participante foi
 *    orientado a tirar um print -- o e-mail é conveniência, não a fonte da
 *    verdade. Derrubar ou atrasar a confirmação porque o SMTP caiu trocaria um
 *    problema pequeno por um grande.
 */
@Component
public class ComprovanteDeInscricao {

    private static final DateTimeFormatter DATA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");

    private final CaixaDeSaida caixaDeSaida;

    public ComprovanteDeInscricao(CaixaDeSaida caixaDeSaida) {
        this.caixaDeSaida = caixaDeSaida;
    }

    public void enviar(Inscricao inscricao, Evento evento, String linkDaConfirmacao) {
        caixaDeSaida.postar(inscricao.getEmail(),
                "Portaria - seu codigo para " + evento.getNome(),
                corpo(inscricao, evento, linkDaConfirmacao));
    }

    private String corpo(Inscricao inscricao, Evento evento, String link) {
        return """
               Olá, %s.

               Sua inscrição em "%s" está confirmada.

               SEU CÓDIGO DE ENTRADA: %s

               Apresente este código na portaria do evento. Guarde esta mensagem
               ou tire um print da tela de confirmação -- o código funciona mesmo
               sem sinal de celular.

               Onde...: %s
               Quando.: %s

               Se precisar ver o comprovante de novo:
               %s

               --
               Portaria
               """.formatted(inscricao.getNome(), evento.getNome(), inscricao.getCodigo(),
                             evento.getLocal(), DATA.format(evento.getInicio()), link);
    }
}
