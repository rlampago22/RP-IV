package br.edu.unipampa.usina.livroturno;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.Immutable;

/**
 * Issue #115 — uma entrada do livro de turno, escrita por um operador.
 *
 * <p><b>Imutável de propósito</b> ({@link Immutable}, sem setters): um registro que pode ser editado
 * depois não serve como livro de turno. Correção é uma entrada nova com {@link #getCorrigeId()}
 * apontando a anterior, que continua visível.
 */
@Entity
@Immutable
@Table(name = "livro_turno_entrada")
public class EntradaLivroTurno {
    public enum Tipo { PASSAGEM_TURNO, MOTIVO_ALERTA, TESTE_REALIZADO, AVISO }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reator_id", nullable = false)
    private String reatorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Tipo tipo;

    @Column(nullable = false)
    private String texto;

    /** Para quem o turno foi passado — só em {@link Tipo#PASSAGEM_TURNO}. */
    private String destinatario;

    @Column(name = "corrige_id")
    private Long corrigeId;

    @Column(name = "autor_email", nullable = false)
    private String autorEmail;

    @Column(name = "autor_nome", nullable = false)
    private String autorNome;

    @Column(name = "registrado_em", nullable = false)
    private Instant registradoEm;

    protected EntradaLivroTurno() { }

    EntradaLivroTurno(String reatorId, Tipo tipo, String texto, String destinatario, Long corrigeId,
                      String autorEmail, String autorNome, Instant registradoEm) {
        this.reatorId = reatorId;
        this.tipo = tipo;
        this.texto = texto;
        this.destinatario = destinatario;
        this.corrigeId = corrigeId;
        this.autorEmail = autorEmail;
        this.autorNome = autorNome;
        this.registradoEm = registradoEm;
    }

    public Long getId() { return id; }
    public String getReatorId() { return reatorId; }
    public Tipo getTipo() { return tipo; }
    public String getTexto() { return texto; }
    public String getDestinatario() { return destinatario; }
    public Long getCorrigeId() { return corrigeId; }
    public String getAutorEmail() { return autorEmail; }
    public String getAutorNome() { return autorNome; }
    public Instant getRegistradoEm() { return registradoEm; }
}
