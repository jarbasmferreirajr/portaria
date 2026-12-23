package br.com.portaria.evento;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * Acesso aos eventos.
 *
 * Os prefixos findBy / existsBy fazem parte do vocabulário reservado do
 * Spring Data: é a partir deles que o framework deriva a consulta SQL
 * automaticamente. Traduzi-los quebraria a derivação.
 */
public interface RepositorioDeEventos extends JpaRepository<Evento, Long> {

    Optional<Evento> findByIdentificadorPublico(String identificadorPublico);

    boolean existsByIdentificadorPublico(String identificadorPublico);

    /**
     * O evento com trava de escrita até o fim da transação (SELECT ... FOR UPDATE).
     *
     * Serve às regras que contam e depois gravam: a última vaga e o último
     * organizador. Duas transações que travam o mesmo evento passam uma de cada
     * vez, e a segunda só conta depois que a primeira gravou. Eventos diferentes
     * não esperam um pelo outro.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Evento e where e.id = :id")
    Optional<Evento> travar(@Param("id") Long id);
}
