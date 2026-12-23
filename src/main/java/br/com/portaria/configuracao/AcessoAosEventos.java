package br.com.portaria.configuracao;

import br.com.portaria.evento.EquipesDosEventos;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * As duas perguntas que a cadeia de filtros faz antes de deixar uma requisição
 * chegar a /eventos/{id}: esta pessoa ORGANIZA o evento? Esta pessoa TRABALHA
 * nele, em qualquer papel?
 *
 * A resposta vem da equipe do evento, nunca da conta: uma conta, sozinha, não
 * dá acesso a evento nenhum. Sem isto, qualquer pessoa autenticada abriria o
 * evento de outra equipe trocando o número na URL, a falha mais comum em
 * sistemas com controle de acesso só por papel.
 *
 * Id que não é número, evento que não existe e evento de outra equipe têm a
 * mesma resposta, 403: o sistema não confirma nem a existência de um evento a
 * quem não está na equipe dele.
 */
@Component
public class AcessoAosEventos {

    private final EquipesDosEventos equipes;

    public AcessoAosEventos(EquipesDosEventos equipes) {
        this.equipes = equipes;
    }

    /** Editar, encerrar, exportar inscritos, montar a equipe. */
    public boolean podeAdministrar(Authentication autenticado, String idDaRota) {
        Long eventoId = idValido(idDaRota);
        return eventoId != null && estaAutenticado(autenticado)
                && equipes.organiza(eventoId, autenticado.getName());
    }

    /** Abrir o painel de portaria e registrar entradas. */
    public boolean podeOperar(Authentication autenticado, String idDaRota) {
        Long eventoId = idValido(idDaRota);
        return eventoId != null && estaAutenticado(autenticado)
                && equipes.trabalhaEm(eventoId, autenticado.getName());
    }

    private static boolean estaAutenticado(Authentication autenticado) {
        return autenticado != null
                && autenticado.isAuthenticated()
                && !(autenticado instanceof AnonymousAuthenticationToken);
    }

    private static Long idValido(String idDaRota) {
        try {
            return idDaRota == null ? null : Long.valueOf(idDaRota);
        } catch (NumberFormatException naoNumerico) {
            return null;
        }
    }
}
