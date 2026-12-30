package br.com.portaria.organizacao;

import br.com.portaria.checkin.CheckIn;
import br.com.portaria.checkin.RepositorioDeCheckIns;
import br.com.portaria.evento.EquipesDosEventos;
import br.com.portaria.evento.Evento;
import br.com.portaria.evento.ServicoDeEventos;
import br.com.portaria.inscricao.Inscricao;
import br.com.portaria.inscricao.ServicoDeInscricoes;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Área do organizador: listar, criar e acompanhar eventos.
 *
 * Mora num pacote próprio, e não em evento, porque a página do evento junta
 * três domínios: o evento, os inscritos e as entradas. Dentro de evento, este
 * controlador faria o pacote apontar para inscricao e checkin, que já apontam
 * para ele, e o ciclo voltaria. Aqui ele é como configuracao: conhece as
 * peças, e nenhuma delas o conhece.
 *
 * Nenhuma checagem de acesso nas rotas com id: só organizador do evento chega
 * a elas, e quem garante isso é a cadeia de filtros (ver ConfiguracaoSeguranca).
 */
@Controller
@RequestMapping("/eventos")
public class ControladorDeEventos {

    private final ServicoDeEventos eventos;
    private final ServicoDeInscricoes inscricoes;
    private final RepositorioDeCheckIns checkIns;
    private final EquipesDosEventos equipes;

    public ControladorDeEventos(ServicoDeEventos eventos, ServicoDeInscricoes inscricoes,
                                RepositorioDeCheckIns checkIns, EquipesDosEventos equipes) {
        this.eventos = eventos;
        this.inscricoes = inscricoes;
        this.checkIns = checkIns;
        this.equipes = equipes;
    }

    /** Dados do formulário de evento -- serve tanto para criar quanto para editar. */
    public static class FormularioDeEvento {

        @NotBlank(message = "Informe o nome do evento")
        @Size(max = 150)
        private String nome;

        @Size(max = 1000)
        private String descricao;

        @NotBlank(message = "Informe o local")
        @Size(max = 200)
        private String local;

        @NotNull(message = "Informe a data e hora de início")
        @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
        private LocalDateTime inicio;

        @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
        private LocalDateTime fim;

        @NotNull(message = "Informe a capacidade")
        @Min(value = 1, message = "A capacidade deve ser maior que zero")
        private Integer capacidade;

        public String getNome() { return nome; }
        public void setNome(String nome) { this.nome = nome; }
        public String getDescricao() { return descricao; }
        public void setDescricao(String descricao) { this.descricao = descricao; }
        public String getLocal() { return local; }
        public void setLocal(String local) { this.local = local; }
        public LocalDateTime getInicio() { return inicio; }
        public void setInicio(LocalDateTime inicio) { this.inicio = inicio; }
        public LocalDateTime getFim() { return fim; }
        public void setFim(LocalDateTime fim) { this.fim = fim; }
        public Integer getCapacidade() { return capacidade; }
        public void setCapacidade(Integer capacidade) { this.capacidade = capacidade; }
    }

    /**
     * Os eventos em que a pessoa está na equipe, cada um com o papel dela ali:
     * o nome leva ao painel do evento para quem organiza, e direto à portaria
     * para quem colabora. Evento de outra equipe não aparece.
     */
    @GetMapping
    public String listar(Authentication autenticado, Model modelo) {
        modelo.addAttribute("participacoes", equipes.participacoesDe(autenticado.getName()));
        if (!modelo.containsAttribute("formulario")) {
            modelo.addAttribute("formulario", new FormularioDeEvento());
        }
        return "eventos/lista";
    }

    /** Qualquer conta cria evento, e quem cria é o primeiro organizador dele. */
    @PostMapping
    public String criar(@ModelAttribute("formulario") @Valid FormularioDeEvento formulario,
                        BindingResult erros, Authentication autenticado, Model modelo) {
        if (erros.hasErrors()) {
            modelo.addAttribute("participacoes", equipes.participacoesDe(autenticado.getName()));
            return "eventos/lista";
        }
        Evento criado = eventos.criar(formulario.getNome(), formulario.getDescricao(),
                formulario.getLocal(), formulario.getInicio(), formulario.getFim(),
                formulario.getCapacidade(), autenticado.getName());
        return "redirect:/eventos/" + criado.getId();
    }

    @GetMapping("/{id}")
    public String detalhar(@PathVariable Long id, Model modelo) {
        Evento evento = eventos.porId(id);
        modelo.addAttribute("evento", evento);
        modelo.addAttribute("inscricoes", inscricoes.listarDoEvento(id));
        modelo.addAttribute("totalInscritos", inscricoes.contarDoEvento(id));
        modelo.addAttribute("totalPresentes", checkIns.contarPorEvento(id));
        // Quem já passou pela portaria, por inscrição. Sem isto o organizador
        // olha a lista e não sabe quem está dentro do evento.
        modelo.addAttribute("entradas", entradasDoEvento(id));
        // O Thymeleaf 3.1 removeu o acesso à requisição dentro do template,
        // então a URL pública absoluta é montada aqui.
        modelo.addAttribute("linkPublico", ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/e/").path(evento.getIdentificadorPublico()).toUriString());
        return "eventos/detalhe";
    }

    // ---------- edição ----------

    @GetMapping("/{id}/editar")
    public String abrirEdicao(@PathVariable Long id, Model modelo) {
        Evento evento = eventos.porId(id);
        modelo.addAttribute("evento", evento);
        if (!modelo.containsAttribute("formulario")) {
            modelo.addAttribute("formulario", formularioDe(evento));
        }
        return "eventos/editar";
    }

    @PostMapping("/{id}/editar")
    public String salvarEdicao(@PathVariable Long id,
                               @ModelAttribute("formulario") @Valid FormularioDeEvento formulario,
                               BindingResult erros, Model modelo, RedirectAttributes atributos) {
        if (erros.hasErrors()) {
            modelo.addAttribute("evento", eventos.porId(id));
            return "eventos/editar";
        }
        try {
            eventos.atualizar(id, formulario.getNome(), formulario.getDescricao(), formulario.getLocal(),
                    formulario.getInicio(), formulario.getFim(), formulario.getCapacidade());
        } catch (ServicoDeEventos.AlteracaoRecusada recusa) {
            modelo.addAttribute("evento", eventos.porId(id));
            modelo.addAttribute("erroEdicao", recusa.getMessage());
            return "eventos/editar";
        }
        atributos.addFlashAttribute("sucesso", "Evento atualizado.");
        return "redirect:/eventos/" + id;
    }

    // ---------- encerramento ----------

    /**
     * Encerra as inscrições.
     *
     * Sem mensagem de confirmação de propósito: o aviso permanente de estado,
     * que aparece na própria página, já diz que as inscrições estão encerradas
     * e o que isso implica. Somar um segundo aviso dizendo o mesmo faria a
     * pessoa ler duas vezes para descobrir que não havia nada de novo.
     */
    @PostMapping("/{id}/encerrar")
    public String encerrar(@PathVariable Long id) {
        eventos.encerrar(id);
        return "redirect:/eventos/" + id;
    }

    /** Reabrir mantém a confirmação: não há aviso permanente para o estado aberto. */
    @PostMapping("/{id}/reabrir")
    public String reabrir(@PathVariable Long id, RedirectAttributes atributos) {
        eventos.reabrir(id);
        atributos.addFlashAttribute("sucesso", "Inscrições reabertas.");
        return "redirect:/eventos/" + id;
    }

    // ---------- exportação ----------

    /**
     * Lista de inscritos em CSV, para o organizador levar o dado para fora do
     * sistema -- planilha, lista de conferência impressa, prestação de contas.
     *
     * Três detalhes que não são capricho:
     *  - BOM de UTF-8 no início, senão o Excel em português abre "João" como
     *    "JoÃ£o";
     *  - ponto e vírgula como separador, que é o que o Excel configurado em
     *    pt-BR espera;
     *  - campo iniciado por =, +, - ou @ recebe um apóstrofo na frente. Sem
     *    isso, um nome como "=cmd" vira fórmula ao abrir a planilha, o que é
     *    um vetor de ataque conhecido (CSV injection).
     */
    @GetMapping("/{id}/inscritos.csv")
    public ResponseEntity<byte[]> exportarInscritos(@PathVariable Long id) {
        Evento evento = eventos.porId(id);
        Map<Long, LocalDateTime> entradas = entradasDoEvento(id);
        List<Inscricao> lista = inscricoes.listarDoEvento(id);

        DateTimeFormatter formato = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        StringBuilder csv = new StringBuilder();
        csv.append("Nome;E-mail;Telefone;Cidade;Motoclube;Codigo;Situacao;Entrada em\r\n");
        for (Inscricao inscricao : lista) {
            LocalDateTime entrada = entradas.get(inscricao.getId());
            csv.append(campo(inscricao.getNome())).append(';')
               .append(campo(inscricao.getEmail())).append(';')
               .append(campo(inscricao.getTelefone())).append(';')
               .append(campo(inscricao.getCidade())).append(';')
               .append(campo(inscricao.getMotoclube())).append(';')
               .append(campo(inscricao.getCodigo())).append(';')
               .append(campo(entrada == null ? "Aguardando" : "Presente")).append(';')
               .append(campo(entrada == null ? "" : formato.format(entrada)))
               .append("\r\n");
        }

        byte[] corpo = ('\uFEFF' + csv.toString()).getBytes(StandardCharsets.UTF_8);
        String arquivo = "inscritos-" + apelido(evento.getNome()) + ".csv";

        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + arquivo + "\"")
                .body(corpo);
    }

    /**
     * Momento de entrada por inscrição.
     *
     * O toMap estrito é intencional: a tabela check_in tem UNIQUE (inscricao_id),
     * então chave repetida aqui significaria que a restrição foi perdida. Falhar
     * alto nesse caso é melhor que escolher silenciosamente uma das entradas.
     */
    private Map<Long, LocalDateTime> entradasDoEvento(Long eventoId) {
        return checkIns.listarPorEvento(eventoId).stream()
                .collect(Collectors.toMap(c -> c.getInscricao().getId(), CheckIn::getRegistradoEm));
    }

    /**
     * Escapa um valor para CSV e neutraliza o que a planilha leria como fórmula.
     * Os seis caracteres são os que a OWASP lista como início de fórmula: os
     * quatro operadores e também tabulação e retorno de carro.
     */
    private static String campo(String valor) {
        String texto = valor == null ? "" : valor;
        if (!texto.isEmpty() && "=+-@\t\r".indexOf(texto.charAt(0)) >= 0) {
            texto = "'" + texto;
        }
        return '"' + texto.replace("\"", "\"\"") + '"';
    }

    /** Nome do evento reduzido ao que é seguro em nome de arquivo. */
    private static String apelido(String texto) {
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        String limpo = semAcento.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        return limpo.isEmpty() ? "evento" : limpo;
    }

    private FormularioDeEvento formularioDe(Evento evento) {
        FormularioDeEvento formulario = new FormularioDeEvento();
        formulario.setNome(evento.getNome());
        formulario.setDescricao(evento.getDescricao());
        formulario.setLocal(evento.getLocal());
        formulario.setInicio(evento.getInicio());
        formulario.setFim(evento.getFim());
        formulario.setCapacidade(evento.getCapacidade());
        return formulario;
    }
}
