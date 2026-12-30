package br.com.portaria.checkin;

import br.com.portaria.evento.EquipesDosEventos;
import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import br.com.portaria.inscricao.ServicoDeInscricoes;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import org.springframework.security.core.Authentication;

/**
 * Painel de portaria: a tela que o operador usa com a fila andando.
 *
 * Só quem está na equipe do evento, em qualquer papel, chega a estas rotas, e
 * quem garante isso é a cadeia de filtros (ver ConfiguracaoSeguranca). Antes,
 * esta classe conferia o vínculo por conta própria; com a regra no filtro,
 * rota nova debaixo de /eventos/{id} já nasce protegida, sem depender de
 * ninguém lembrar de chamar a checagem.
 */
@Controller
@RequestMapping("/eventos/{id}/checkin")
public class ControladorDeCheckIn {

    private final ServicoDeEventos eventos;
    private final ServicoDeInscricoes inscricoes;
    private final ServicoDeCheckIn servicoDeCheckIn;
    private final RepositorioDeCheckIns checkIns;
    private final EquipesDosEventos equipes;

    public ControladorDeCheckIn(ServicoDeEventos eventos, ServicoDeInscricoes inscricoes,
                                ServicoDeCheckIn servicoDeCheckIn, RepositorioDeCheckIns checkIns,
                                EquipesDosEventos equipes) {
        this.eventos = eventos;
        this.inscricoes = inscricoes;
        this.servicoDeCheckIn = servicoDeCheckIn;
        this.checkIns = checkIns;
        this.equipes = equipes;
    }

    @GetMapping
    public String painel(@PathVariable Long id, Authentication autenticado, Model modelo) {
        preencherPainel(id, modelo);
        // Decide para onde o "voltar" leva: a página do evento é só de
        // organizador, e o colaborador que clicasse nela receberia 403.
        modelo.addAttribute("organizador", equipes.organiza(id, autenticado.getName()));
        return "checkin/painel";
    }

    /**
     * Recebe o código digitado (ou tecladeado por um leitor USB, que se comporta
     * como teclado) e devolve APENAS o fragmento do painel -- o htmx troca esse
     * pedaço da página sem recarregar, mantendo o operador no mesmo lugar.
     *
     * Se o JavaScript estiver desligado, o mesmo endereço responde a um POST
     * comum e o navegador simplesmente renderiza o fragmento. A portaria nunca
     * para de funcionar por causa do front-end.
     */
    @PostMapping
    public String registrar(@PathVariable Long id,
                            @RequestParam("codigo") String codigo,
                            Authentication autenticado,
                            Model modelo) {
        String operador = autenticado.getName();
        ResultadoCheckIn resultado = servicoDeCheckIn.registrarPorCodigo(codigo, id, operador);

        modelo.addAttribute("resultado", resultado);
        modelo.addAttribute("codigoDigitado", codigo);
        preencherPainel(id, modelo);
        return "checkin/painel :: painel";
    }

    private void preencherPainel(Long id, Model modelo) {
        Evento evento = eventos.porId(id);
        modelo.addAttribute("evento", evento);
        modelo.addAttribute("presentes", checkIns.listarPorEvento(id));
        modelo.addAttribute("totalPresentes", checkIns.contarPorEvento(id));
        modelo.addAttribute("totalInscritos", inscricoes.contarDoEvento(id));
    }
}
