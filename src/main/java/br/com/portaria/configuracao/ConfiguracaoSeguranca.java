package br.com.portaria.configuracao;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Configuração de autenticação e de acesso às rotas.
 */
@Configuration
public class ConfiguracaoSeguranca {

    // A partir da Sprint 3 os usuários vivem no banco: quem responde ao Spring
    // Security é ServicoDeDetalhesDoUsuario, descoberto automaticamente por ser
    // o único bean de UserDetailsService do contexto. O usuário fixo em memória
    // saiu daqui porque não se altera nem se recupera a senha de quem não é
    // persistido.

    @Bean
    public PasswordEncoder codificadorDeSenha() {
        return new BCryptPasswordEncoder();
    }

    /**
     * As exceções do console do H2 são amarradas à propriedade que liga o
     * console, e não a um nome de perfil.
     *
     * A diferença importa: amarrar ao perfil deixaria as regras valendo em
     * qualquer ambiente que por descuido subisse com o perfil de
     * desenvolvimento, mesmo sem console nenhum. Amarrando à propriedade, as
     * exceções existem exatamente enquanto existe aquilo que as justifica --
     * e no perfil do PostgreSQL, onde o console não sobe, o sistema roda com
     * CSRF íntegro e X-Frame-Options em DENY.
     */
    @Bean
    public SecurityFilterChain cadeiaDeFiltros(
            HttpSecurity http,
            AcessoAosEventos acesso,
            @Value("${spring.h2.console.enabled:false}") boolean consoleH2Ativo) throws Exception {

        // Substitui AntPathRequestMatcher, removido no Spring Security 7.
        // O builder resolve os padrões contra o servlet padrão da aplicação.
        PathPatternRequestMatcher.Builder caminho = PathPatternRequestMatcher.withDefaults();

        http
            .authorizeHttpRequests(rotas -> {
                // Área pública: inscrição do participante e recursos estáticos.
                // /webjars/** precisa entrar aqui porque a própria tela de login
                // carrega o htmx dali; um 401 nesse script faz o navegador abrir
                // a caixa nativa de autenticação por cima da página.
                // Quem esqueceu a senha não consegue autenticar-se: as duas
                // rotas da recuperação precisam ser públicas por definição. O
                // cadastro também, porque quem ainda não tem conta não entra.
                // /error também: é para lá que o servidor encaminha um 404 da
                // página pública, e sem isso o participante, que não tem conta,
                // seria mandado para a tela de login em vez de ver o erro.
                rotas.requestMatchers("/e/**", "/login", "/cadastro", "/recuperar-senha", "/redefinir-senha", "/error",
                                      "/css/**", "/js/**", "/fontes/**", "/webjars/**",
                                      "/favicon.ico", "/favicon.svg").permitAll();

                if (consoleH2Ativo) {
                    rotas.requestMatchers(caminho.matcher("/h2-console/**")).permitAll();
                }

                // A lista de eventos e a criação servem a qualquer conta: cada
                // pessoa vê só os eventos em que está na equipe, e quem cria
                // um evento vira o primeiro organizador dele.
                rotas.requestMatchers(caminho.matcher("/eventos")).authenticated();

                // Daqui para baixo, o acesso depende do evento da URL, e é
                // decidido AQUI, num lugar só, e não em cada controlador. Uma
                // rota nova debaixo de /eventos/{id} já nasce protegida.
                //
                // O painel de portaria é para toda a equipe do evento. A ordem
                // importa: esta regra precisa vir antes da seguinte, que
                // também casaria com /eventos/{id}/checkin.
                rotas.requestMatchers(caminho.matcher("/eventos/{id}/checkin/**"))
                        .access((autenticacao, contexto) -> new AuthorizationDecision(
                                acesso.podeOperar(autenticacao.get(), contexto.getVariables().get("id"))));

                // Todo o resto do evento é administração: só organizador dele.
                rotas.requestMatchers(caminho.matcher("/eventos/{id}/**"))
                        .access((autenticacao, contexto) -> new AuthorizationDecision(
                                acesso.podeAdministrar(autenticacao.get(), contexto.getVariables().get("id"))));

                rotas.anyRequest().authenticated();
            })
            .formLogin(formulario -> formulario
                .loginPage("/login")
                .defaultSuccessUrl("/eventos", true)
                .permitAll()
            )
            .logout(saida -> saida
                // Só POST. Com o caminho sozinho, o matcher aceitaria qualquer
                // método, e um link ou uma imagem em outro site deslogaria quem
                // abrisse a página: o CSRF não protege requisições GET.
                .logoutRequestMatcher(caminho.matcher(HttpMethod.POST, "/logout"))
                .logoutSuccessUrl("/login?saiu")
                .permitAll()
            );

        if (consoleH2Ativo) {
            // O console do H2 roda dentro de um frame e não envia token CSRF.
            // As duas exceções existem só por causa dele, e caem junto com ele.
            http.csrf(csrf -> csrf.ignoringRequestMatchers(caminho.matcher("/h2-console/**")))
                .headers(cabecalhos -> cabecalhos.frameOptions(frame -> frame.sameOrigin()));
        }

        // Sem httpBasic: com ele configurado, qualquer 401 vira um desafio
        // WWW-Authenticate e o navegador abre a caixa nativa de login, em vez
        // de levar a pessoa ao formulário da aplicação.
        return http.build();
    }
}
