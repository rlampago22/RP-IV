package br.edu.unipampa.usina.alarmes;

import br.edu.unipampa.usina.infraestruturaeventos.MedicaoRegistrada;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Entidade de alarme com ciclo de vida (ativo, reconhecido, resolvido) e rastreabilidade. */
public final class Alarme {
    public enum Status {
        ATIVO,
        RECONHECIDO,
        RESOLVIDO
    }

    private final String id;
    private final MedicaoRegistrada origem;
    private SeveridadeAlarme severidade;
    private final Instant criadoEm;
    private List<String> destinatarios = List.of();
    private boolean emitido;
    private boolean registrado;
    private Status status = Status.ATIVO;
    private String operadorReconhecimento;
    private Instant momentoReconhecimento;
    private String justificativaReconhecimento;
    private String responsavelSolucao;
    private String solucao;
    private Instant momentoSolucao;

    public Alarme(MedicaoRegistrada origem) {
        this(origem, SeveridadeAlarme.CRITICA);
    }

    public Alarme(MedicaoRegistrada origem, SeveridadeAlarme severidade) {
        this(UUID.randomUUID().toString().substring(0, 8).toUpperCase(), origem, severidade, Instant.now());
    }

    private Alarme(String id, MedicaoRegistrada origem, SeveridadeAlarme severidade, Instant criadoEm) {
        this.id = id;
        this.origem = origem;
        if (severidade == null) {
            throw new IllegalArgumentException("A severidade do alarme é obrigatória.");
        }
        this.severidade = severidade;
        this.criadoEm = criadoEm;
    }

    /**
     * RF05/RNF09 — reconstrói, a partir do que o {@code RegistroAlarme} persistiu, um alarme
     * pendente após reiniciar o processo. Só restaura o estado já validado quando a transição
     * aconteceu de verdade (não repete as checagens de {@link #reconhecer} / {@link #resolver},
     * nem carimba {@link Instant#now()} de novo — os instantes vêm do banco).
     */
    static Alarme reconstituir(
        String id,
        MedicaoRegistrada origem,
        SeveridadeAlarme severidade,
        Instant criadoEm,
        List<String> destinatarios,
        Status status,
        String operadorReconhecimento,
        Instant momentoReconhecimento,
        String justificativaReconhecimento,
        String responsavelSolucao,
        String solucao,
        Instant momentoSolucao
    ) {
        Alarme alarme = new Alarme(id, origem, severidade, criadoEm);
        alarme.destinatarios = destinatarios == null ? List.of() : List.copyOf(destinatarios);
        alarme.emitido = true;
        alarme.registrado = true;
        alarme.status = status;
        alarme.operadorReconhecimento = operadorReconhecimento;
        alarme.momentoReconhecimento = momentoReconhecimento;
        alarme.justificativaReconhecimento = justificativaReconhecimento;
        alarme.responsavelSolucao = responsavelSolucao;
        alarme.solucao = solucao;
        alarme.momentoSolucao = momentoSolucao;
        return alarme;
    }

    public void emitirAlerta(List<String> destinatarios) {
        if (destinatarios == null || destinatarios.isEmpty()) {
            throw new IllegalArgumentException("O alarme precisa de destinatários explícitos.");
        }
        this.destinatarios = List.copyOf(destinatarios);
        this.emitido = true;
    }

    public void registrarEvento() {
        if (!emitido) {
            throw new IllegalStateException("O alarme deve ser emitido antes do registro.");
        }
        this.registrado = true;
    }

    public void reconhecer(String operador, String justificativa) {
        if (!emitido) {
            throw new IllegalStateException("O alarme precisa ter sido emitido para ser reconhecido.");
        }
        if (status != Status.ATIVO) {
            throw new IllegalStateException("Somente um alarme ativo pode ser reconhecido.");
        }
        this.operadorReconhecimento = operador != null ? operador : "Operador";
        this.justificativaReconhecimento = justificativa != null ? justificativa : "Alerta validado";
        this.momentoReconhecimento = Instant.now();
        this.status = Status.RECONHECIDO;
    }

    public void resolver(String responsavel, String solucao) {
        if (status != Status.RECONHECIDO) {
            throw new IllegalStateException("O alarme precisa ser reconhecido antes de ser resolvido.");
        }
        this.responsavelSolucao = responsavel != null ? responsavel : "Operador";
        this.solucao = solucao != null ? solucao : "Parametro normalizado";
        this.momentoSolucao = Instant.now();
        this.status = Status.RESOLVIDO;
    }

    public String getId() {
        return id;
    }

    public MedicaoRegistrada getOrigem() {
        return origem;
    }

    public SeveridadeAlarme getSeveridade() {
        return severidade;
    }

    public boolean elevarSeveridade(SeveridadeAlarme novaSeveridade) {
        if (severidade == SeveridadeAlarme.ATENCAO && novaSeveridade == SeveridadeAlarme.CRITICA) {
            severidade = novaSeveridade;
            return true;
        }
        return false;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public List<String> getDestinatarios() {
        return destinatarios;
    }

    public boolean isRegistrado() {
        return registrado;
    }

    public Status getStatus() {
        return status;
    }

    public boolean isAtivo() {
        return status == Status.ATIVO;
    }

    public boolean isReconhecido() {
        return status == Status.RECONHECIDO;
    }

    public boolean isResolvido() {
        return status == Status.RESOLVIDO;
    }

    public String getOperadorReconhecimento() {
        return operadorReconhecimento;
    }

    public Instant getMomentoReconhecimento() {
        return momentoReconhecimento;
    }

    public String getSolucao() {
        return solucao;
    }

    public String getJustificativaReconhecimento() {
        return justificativaReconhecimento;
    }

    public String getResponsavelSolucao() {
        return responsavelSolucao;
    }

    public Instant getMomentoSolucao() {
        return momentoSolucao;
    }
}
