package br.com.portaria.evento;

import java.util.List;

/**
 * Quem trabalha em cada evento, e em qual papel.
 *
 * Mesma inversão de dependência de ContagemDeInscritos, pelo mesmo motivo: a
 * equipe mora no pacote "usuario", que já depende de "evento" (um membro é
 * vínculo entre uma pessoa e um evento). Se "evento" fosse buscar a equipe
 * diretamente, os dois pacotes ficariam num ciclo. Quem precisa da informação
 * declara o contrato; quem sabe respondê-lo se adapta.
 *
 * É também a base do controle de acesso: a cadeia de filtros do Spring
 * Security pergunta a este contrato se a pessoa organiza, ou trabalha, no
 * evento da URL antes de deixar a requisição chegar ao controlador.
 */
public interface EquipesDosEventos {

    /**
     * Um evento e o papel de quem está olhando para ele.
     *
     * Os dois métodos no estilo JavaBean existem para os templates: a
     * expressão ${p.organizador} do Thymeleaf procura getter, e não o acessor
     * de record.
     */
    record Participacao(Evento evento, boolean organizador) {

        public Evento getEvento() {
            return evento;
        }

        public boolean isOrganizador() {
            return organizador;
        }
    }

    /**
     * Põe quem criou o evento como o primeiro organizador. Roda na mesma
     * transação da criação: um evento sem organizador ficaria inacessível.
     */
    void fundar(Evento evento, String emailDoOrganizador);

    /** Os eventos em que a pessoa está na equipe, mais recentes primeiro. */
    List<Participacao> participacoesDe(String email);

    /** A pessoa é organizadora deste evento? */
    boolean organiza(Long eventoId, String email);

    /** A pessoa está na equipe deste evento, em qualquer papel? */
    boolean trabalhaEm(Long eventoId, String email);
}
