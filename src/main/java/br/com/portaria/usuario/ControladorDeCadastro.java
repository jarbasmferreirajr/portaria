package br.com.portaria.usuario;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Tela pública de cadastro. Quem ainda não tem conta não consegue fazer
 * login, então esta página não pode exigir autenticação.
 */
@Controller
@RequestMapping("/cadastro")
public class ControladorDeCadastro {

    private static final String PAGINA = "conta/cadastro";

    private final ServicoDeCadastro cadastro;

    public ControladorDeCadastro(ServicoDeCadastro cadastro) {
        this.cadastro = cadastro;
    }

    public static class FormularioCadastro {

        @NotBlank(message = "Informe seu nome")
        @Size(max = 150)
        private String nome;

        @NotBlank(message = "Informe seu e-mail")
        @Email(message = "E-mail inválido")
        @Size(max = 150)
        private String email;

        public String getNome() { return nome; }
        public void setNome(String nome) { this.nome = nome; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
    }

    @GetMapping
    public String abrir(Model modelo) {
        if (!modelo.containsAttribute("formulario")) {
            modelo.addAttribute("formulario", new FormularioCadastro());
        }
        return PAGINA;
    }

    @PostMapping
    public String cadastrar(@ModelAttribute("formulario") @Valid FormularioCadastro formulario,
                            BindingResult erros) {
        if (erros.hasErrors()) {
            return PAGINA;
        }

        String urlBase = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        cadastro.solicitar(formulario.getNome(), formulario.getEmail(), urlBase);

        // Sempre o mesmo destino, exista ou não a conta: a resposta não pode
        // revelar quais e-mails estão cadastrados.
        return "redirect:/cadastro?enviado";
    }
}
