package br.com.portaria.usuario;

import br.com.portaria.Fuso;
import br.com.portaria.evento.Evento;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;

/**
 * Vínculo entre uma pessoa e um evento em que ela trabalha, com o papel dela
 * ali: organizadora ou colaboradora.
 *
 * O vínculo é com o EVENTO, e não um papel global do usuário: quem ajudou num
 * encontro não fica com acesso aos próximos, e a mesma pessoa pode organizar
 * um evento e colaborar em outro.
 */
@Entity
@Table(name = "membro_equipe")
public class MembroDaEquipe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "evento_id", nullable = false)
    private Evento evento;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    /**
     * Gravado como texto, igual em V8. O JdbcTypeCode impede o Hibernate de
     * esperar o tipo ENUM nativo do H2, que o validate acusaria como diferente
     * do VARCHAR criado pela migração.
     */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PapelNaEquipe papel;

    @Column(length = 60)
    private String funcao;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now(Fuso.BRASILIA);

    protected MembroDaEquipe() {
        // Exigido pela JPA; não usar diretamente.
    }

    public MembroDaEquipe(Evento evento, Usuario usuario, PapelNaEquipe papel, String funcao) {
        this.evento = evento;
        this.usuario = usuario;
        this.papel = papel;
        this.funcao = funcao;
        this.criadoEm = LocalDateTime.now(Fuso.BRASILIA);
    }

    /** Troca o papel. Quem pode trocar, e quando, é regra de ServicoDaEquipe. */
    void mudarPapel(PapelNaEquipe novoPapel) {
        this.papel = novoPapel;
    }

    public boolean isOrganizador() {
        return papel == PapelNaEquipe.ORGANIZADOR;
    }

    public Long getId() { return id; }
    public Evento getEvento() { return evento; }
    public Usuario getUsuario() { return usuario; }
    public PapelNaEquipe getPapel() { return papel; }
    public String getFuncao() { return funcao; }
    public LocalDateTime getCriadoEm() { return criadoEm; }
}
