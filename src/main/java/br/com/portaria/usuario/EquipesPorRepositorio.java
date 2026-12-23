package br.com.portaria.usuario;

import br.com.portaria.evento.Evento;
import br.com.portaria.evento.EquipesDosEventos;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Lado adaptador da inversão de dependência declarada em EquipesDosEventos. */
@Component
public class EquipesPorRepositorio implements EquipesDosEventos {

    private final RepositorioDaEquipe equipe;
    private final RepositorioDeUsuarios usuarios;

    public EquipesPorRepositorio(RepositorioDaEquipe equipe, RepositorioDeUsuarios usuarios) {
        this.equipe = equipe;
        this.usuarios = usuarios;
    }

    /**
     * Sem conta, sem evento: quem cria um evento está sempre autenticado, então
     * a conta existe. Se não existir, é falha de programação, e ela desfaz a
     * criação do evento inteiro em vez de deixar um evento sem organizador.
     */
    @Override
    @Transactional
    public void fundar(Evento evento, String emailDoOrganizador) {
        Usuario organizador = usuarios.findByEmail(Usuario.normalizarEmail(emailDoOrganizador))
                .orElseThrow(() -> new IllegalStateException(
                        "Conta inexistente não pode organizar evento: " + emailDoOrganizador));
        equipe.save(new MembroDaEquipe(evento, organizador, PapelNaEquipe.ORGANIZADOR, null));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Participacao> participacoesDe(String email) {
        return equipe.participacoesDe(Usuario.normalizarEmail(email)).stream()
                .map(membro -> new Participacao(membro.getEvento(), membro.isOrganizador()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean organiza(Long eventoId, String email) {
        return equipe.temPapel(eventoId, Usuario.normalizarEmail(email), PapelNaEquipe.ORGANIZADOR);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean trabalhaEm(Long eventoId, String email) {
        return equipe.temVinculo(eventoId, Usuario.normalizarEmail(email));
    }
}
