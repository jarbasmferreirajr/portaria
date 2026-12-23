package br.com.portaria.usuario;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Equipe de organização do evento: quem administra e quem trabalha no dia.
 *
 * Nenhuma checagem de acesso aqui: só organizador do evento chega a estas
 * rotas, e quem garante isso é a cadeia de filtros (ver ConfiguracaoSeguranca).
 */
@Controller
@RequestMapping("/eventos/{eventoId}/equipe")
public class ControladorDaEquipe {

    private static final String PAGINA = "eventos/equipe";

    private final ServicoDeEventos eventos;
    private final ServicoDaEquipe equipe;

    public ControladorDaEquipe(ServicoDeEventos eventos, ServicoDaEquipe equipe) {
        this.eventos = eventos;
        this.equipe = equipe;
    }

    public static class FormularioMembro {

        @NotBlank(message = "Informe o nome")
        @Size(max = 150)
        private String nome;

        @NotBlank(message = "Informe o e-mail")
        @Email(message = "E-mail inválido")
        @Size(max = 150)
        private String email;

        @NotNull(message = "Escolha o papel")
        private PapelNaEquipe papel = PapelNaEquipe.COLABORADOR;

        @Size(max = 60)
        private String funcao;

        public String getNome() { return nome; }
        public void setNome(String nome) { this.nome = nome; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public PapelNaEquipe getPapel() { return papel; }
        public void setPapel(PapelNaEquipe papel) { this.papel = papel; }
        public String getFuncao() { return funcao; }
        public void setFuncao(String funcao) { this.funcao = funcao; }
    }

    @GetMapping
    public String listar(@PathVariable Long eventoId, Authentication autenticado, Model modelo) {
        preencher(eventoId, autenticado, modelo);
        return PAGINA;
    }

    @PostMapping
    public String incluir(@PathVariable Long eventoId,
                          @ModelAttribute("formulario") @Valid FormularioMembro formulario,
                          BindingResult erros, Authentication autenticado, Model modelo,
                          RedirectAttributes atributos) {

        if (erros.hasErrors()) {
            preencher(eventoId, autenticado, modelo);
            return PAGINA;
        }

        Evento evento = eventos.porId(eventoId);
        String urlBase = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        String comoPapel = formulario.getPapel() == PapelNaEquipe.ORGANIZADOR ? "organizador" : "colaborador";

        try {
            ServicoDaEquipe.Resultado resultado = equipe.incluir(
                    evento, formulario.getNome(), formulario.getEmail(),
                    formulario.getPapel(), formulario.getFuncao(), urlBase);

            atributos.addFlashAttribute("sucesso",
                    resultado == ServicoDaEquipe.Resultado.CONVIDADO
                            ? "Convite enviado para " + formulario.getEmail()
                              + ". A pessoa entra como " + comoPapel + " e define a própria senha pelo link."
                            : formulario.getEmail() + " já tinha conta e entrou na equipe como " + comoPapel + ".");

        } catch (ServicoDaEquipe.InclusaoRecusada recusa) {
            modelo.addAttribute("erroInclusao", recusa.getMessage());
            preencher(eventoId, autenticado, modelo);
            return PAGINA;
        }

        return "redirect:/eventos/" + eventoId + "/equipe";
    }

    @PostMapping("/copiar")
    public String copiar(@PathVariable Long eventoId, @RequestParam("origemId") Long origemId,
                         Authentication autenticado, RedirectAttributes atributos) {
        Evento destino = eventos.porId(eventoId);
        String urlBase = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        try {
            ServicoDaEquipe.ResultadoDaCopia resultado =
                    equipe.copiar(destino, origemId, autenticado.getName(), urlBase);
            atributos.addFlashAttribute("sucesso", resumoDaCopia(resultado));
        } catch (ServicoDaEquipe.InclusaoRecusada recusa) {
            atributos.addFlashAttribute("erroFlash", recusa.getMessage());
        }
        return "redirect:/eventos/" + eventoId + "/equipe";
    }

    private static String resumoDaCopia(ServicoDaEquipe.ResultadoDaCopia resultado) {
        if (resultado.incluidos() == 0) {
            return "Ninguém novo para incluir: toda a equipe daquele evento já está neste.";
        }
        String texto = resultado.incluidos() == 1
                ? "Equipe copiada: 1 pessoa incluída"
                : "Equipe copiada: " + resultado.incluidos() + " pessoas incluídas";
        if (resultado.jaEstavam() > 0) {
            texto += ", " + resultado.jaEstavam() + " já estava" + (resultado.jaEstavam() == 1 ? "" : "m") + " aqui";
        }
        texto += ".";
        if (resultado.convidados() > 0) {
            texto += " " + resultado.convidados() + (resultado.convidados() == 1
                    ? " pessoa ainda não tinha senha e recebeu convite."
                    : " pessoas ainda não tinham senha e receberam convite.");
        }
        return texto;
    }

    @PostMapping("/{membroId}/reenviar-convite")
    public String reenviarConvite(@PathVariable Long eventoId, @PathVariable Long membroId,
                                  RedirectAttributes atributos) {
        String urlBase = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        try {
            String email = equipe.reenviarConvite(eventoId, membroId, urlBase);
            atributos.addFlashAttribute("sucesso", "Convite reenviado para " + email + ".");
        } catch (ServicoDaEquipe.InclusaoRecusada recusa) {
            atributos.addFlashAttribute("erroFlash", recusa.getMessage());
        }
        return "redirect:/eventos/" + eventoId + "/equipe";
    }

    @PostMapping("/{membroId}/papel")
    public String mudarPapel(@PathVariable Long eventoId, @PathVariable Long membroId,
                             @RequestParam("papel") PapelNaEquipe papel,
                             Authentication autenticado, RedirectAttributes atributos) {
        try {
            ServicoDaEquipe.MudancaDePapel mudanca = equipe.mudarPapel(eventoId, membroId, papel);
            String comoPapel = papel == PapelNaEquipe.ORGANIZADOR ? "organizador" : "colaborador";
            // Organizador que passa a colaborador perde a página da equipe nesse
            // instante: voltar para ela daria 403. A portaria do evento continua.
            if (papel == PapelNaEquipe.COLABORADOR
                    && mudanca.email().equals(Usuario.normalizarEmail(autenticado.getName()))) {
                atributos.addFlashAttribute("sucesso",
                        "Você agora é colaborador deste evento e continua com acesso à portaria.");
                return "redirect:/eventos";
            }
            atributos.addFlashAttribute("sucesso", mudanca.nome() + " agora é " + comoPapel + " deste evento.");
        } catch (ServicoDaEquipe.InclusaoRecusada recusa) {
            atributos.addFlashAttribute("erroFlash", recusa.getMessage());
        }
        return "redirect:/eventos/" + eventoId + "/equipe";
    }

    @PostMapping("/{membroId}/remover")
    public String remover(@PathVariable Long eventoId, @PathVariable Long membroId,
                          Authentication autenticado, RedirectAttributes atributos) {
        try {
            String removido = equipe.remover(eventoId, membroId);
            // Organizador que sai da própria equipe perde o acesso ao evento
            // nesse instante: voltar para a página da equipe daria 403.
            if (removido.equals(Usuario.normalizarEmail(autenticado.getName()))) {
                atributos.addFlashAttribute("sucesso", "Você saiu da equipe deste evento.");
                return "redirect:/eventos";
            }
            atributos.addFlashAttribute("sucesso",
                    "Pessoa removida da equipe. A conta e os check-ins registrados por ela permanecem.");
        } catch (ServicoDaEquipe.InclusaoRecusada recusa) {
            atributos.addFlashAttribute("erroFlash", recusa.getMessage());
        }
        return "redirect:/eventos/" + eventoId + "/equipe";
    }

    private void preencher(Long eventoId, Authentication autenticado, Model modelo) {
        modelo.addAttribute("evento", eventos.porId(eventoId));
        modelo.addAttribute("membros", equipe.listar(eventoId));
        modelo.addAttribute("eventosParaCopiar", equipe.eventosParaCopiar(autenticado.getName(), eventoId));
        if (!modelo.containsAttribute("formulario")) {
            modelo.addAttribute("formulario", new FormularioMembro());
        }
    }
}
