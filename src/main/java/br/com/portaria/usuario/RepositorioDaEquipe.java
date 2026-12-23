package br.com.portaria.usuario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Acesso às equipes dos eventos.
 *
 * Os e-mails comparados aqui já chegam normalizados: Usuario guarda o e-mail
 * em minúsculas, e quem chama passa por Usuario.normalizarEmail.
 */
public interface RepositorioDaEquipe extends JpaRepository<MembroDaEquipe, Long> {

    /**
     * A equipe de um evento já com os dados da pessoa, organizadores primeiro.
     * O join fetch é obrigatório: open-in-view está desligado.
     */
    @Query("""
           select m from MembroDaEquipe m
             join fetch m.usuario u
            where m.evento.id = :eventoId
            order by m.papel desc, u.nome asc
           """)
    List<MembroDaEquipe> listarPorEvento(@Param("eventoId") Long eventoId);

    boolean existsByEventoIdAndUsuarioId(Long eventoId, Long usuarioId);

    long countByEventoIdAndPapel(Long eventoId, PapelNaEquipe papel);

    /** Onde esta pessoa trabalha: é a lista que ela vê ao entrar. */
    @Query("""
           select m from MembroDaEquipe m
             join fetch m.evento e
            where m.usuario.email = :email
            order by e.inicio desc
           """)
    List<MembroDaEquipe> participacoesDe(@Param("email") String email);

    /** Usada no controle de acesso: esta pessoa tem este papel neste evento? */
    @Query("""
           select count(m) > 0 from MembroDaEquipe m
            where m.evento.id = :eventoId and m.usuario.email = :email and m.papel = :papel
           """)
    boolean temPapel(@Param("eventoId") Long eventoId, @Param("email") String email,
                     @Param("papel") PapelNaEquipe papel);

    /** Usada no controle de acesso: esta pessoa está na equipe deste evento? */
    @Query("""
           select count(m) > 0 from MembroDaEquipe m
            where m.evento.id = :eventoId and m.usuario.email = :email
           """)
    boolean temVinculo(@Param("eventoId") Long eventoId, @Param("email") String email);

    /** Um membro desta equipe, com evento e pessoa carregados. */
    @Query("""
           select m from MembroDaEquipe m
             join fetch m.evento
             join fetch m.usuario
            where m.id = :membroId and m.evento.id = :eventoId
           """)
    Optional<MembroDaEquipe> buscarNoEvento(@Param("eventoId") Long eventoId,
                                            @Param("membroId") Long membroId);
}
