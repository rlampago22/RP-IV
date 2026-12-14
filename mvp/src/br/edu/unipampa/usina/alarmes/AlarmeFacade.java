package br.edu.unipampa.usina.alarmes;

import br.edu.unipampa.usina.infraestruturaeventos.AlarmeEmitido;
import br.edu.unipampa.usina.infraestruturaeventos.AlarmeReconhecido;
import br.edu.unipampa.usina.infraestruturaeventos.AlarmeResolvido;
import br.edu.unipampa.usina.infraestruturaeventos.EventBus;
import br.edu.unipampa.usina.infraestruturaeventos.EventoDominio;
import br.edu.unipampa.usina.infraestruturaeventos.IEventSubscriber;
import br.edu.unipampa.usina.infraestruturaeventos.MedicaoRegistrada;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Consome medições e orquestra avaliação, criação, notificação e ciclo de vida do alarme. */
public final class AlarmeFacade implements IEventSubscriber {
    private static final List<String> DESTINATARIOS =
        List.of("Operador de Reator", "Supervisao Central");

    private final EventBus eventBus;
    private final AvaliadorLimiar avaliador;
    private final AlarmeFactory factory;
    private final RegistroAlarme registro;
    private final List<Alarme> alarmes = new ArrayList<>();

    public AlarmeFacade(EventBus eventBus, AvaliadorLimiar avaliador, AlarmeFactory factory) {
        this(eventBus, avaliador, factory, null);
    }

    /**
     * {@code registro} pode ser nulo (sem persistência, ex.: testes unitários) — nesse caso o
     * ciclo de vida do alarme só existe em memória, como antes da #122. Com registro, alarmes
     * pendentes de um processo anterior são recarregados aqui (RF05/RNF09).
     */
    public AlarmeFacade(EventBus eventBus, AvaliadorLimiar avaliador, AlarmeFactory factory, RegistroAlarme registro) {
        this.eventBus = eventBus;
        this.avaliador = avaliador;
        this.factory = factory;
        this.registro = registro;
        if (registro != null) {
            alarmes.addAll(registro.consultarPendentes());
        }
        eventBus.assinar(MedicaoRegistrada.class, this);
    }

    @Override
    public void onEvento(EventoDominio evento) {
        if (!(evento instanceof MedicaoRegistrada medicao)) {
            return;
        }
        processarAvaliacao(medicao);
    }

    public synchronized Alarme processarAvaliacao(MedicaoRegistrada medicao) {
        return avaliador.avaliar(medicao)
            .map(severidade -> processarAvaliacao(medicao, severidade))
            .orElse(null);
    }

    /** Compatibilidade com chamadas que informam somente a violação binária. */
    public synchronized Alarme processarAvaliacao(MedicaoRegistrada medicao, boolean violado) {
        if (!violado) {
            System.out.println("[LIMIAR OK] Medicao dentro da faixa segura.");
            return null;
        }
        return processarAvaliacao(medicao, SeveridadeAlarme.CRITICA);
    }

    public synchronized Alarme processarAvaliacao(
        MedicaoRegistrada medicao,
        SeveridadeAlarme severidade
    ) {
        // Um alarme por ocorrência: novas leituras do mesmo sensor não abrem alarmes duplicados.
        long sensorId = medicao.sensorId();
        Optional<Alarme> aberto = alarmes.stream()
            .filter(a -> !a.isResolvido() && a.getOrigem().sensorId() == sensorId)
            .findFirst();
        if (aberto.isPresent()) {
            Alarme existente = aberto.get();
            if (existente.elevarSeveridade(severidade)) {
                if (registro != null) {
                    registro.atualizarSeveridade(existente);
                }
                publicarAlarme(medicao, existente, severidade);
                return existente;
            }
            System.out.println("[ALARME EM ABERTO] Sensor " + sensorId + " ja possui alarme nao resolvido.");
            return null;
        }

        Alarme alarme = factory.criar(medicao, severidade);
        alarme.emitirAlerta(DESTINATARIOS);
        alarme.registrarEvento();
        alarmes.add(alarme);
        if (registro != null) {
            registro.inserir(alarme);
        }

        publicarAlarme(medicao, alarme, severidade);
        return alarme;
    }

    private void publicarAlarme(
        MedicaoRegistrada medicao,
        Alarme alarme,
        SeveridadeAlarme severidade
    ) {
        String faixa = severidade == SeveridadeAlarme.CRITICA
            ? "fora da faixa segura"
            : "fora da faixa de atencao";
        String mensagem = String.format(
            Locale.ROOT,
            "%s · %s %s: %.2f %s",
            medicao.reatorId(),
            medicao.tipoSensor(),
            faixa,
            medicao.valor(),
            medicao.unidade()
        );
        System.out.println("[ALARME " + severidade + "] " + mensagem);
        System.out.println("[NOTIFICACAO] " + String.join(" e ", DESTINATARIOS));

        eventBus.publicar(new AlarmeEmitido(
            medicao.reatorId(),
            alarme.getCriadoEm(),
            alarme.getId(),
            medicao.sensorId(),
            severidade.name(),
            mensagem,
            alarme.getDestinatarios()
        ));
    }

    public synchronized boolean reconhecerAlarme(String alarmeId, String operador, String justificativa) {
        Optional<Alarme> encontrado = alarmes.stream()
            .filter(a -> a.getId().equalsIgnoreCase(alarmeId) && a.isAtivo())
            .findFirst();
        if (encontrado.isPresent()) {
            Alarme a = encontrado.get();
            a.reconhecer(operador, justificativa);
            if (registro != null) {
                registro.atualizarReconhecimento(a);
            }
            System.out.printf(
                Locale.ROOT,
                "[ALARME RECONHECIDO] %s por %s: %s%n",
                alarmeId,
                operador,
                justificativa
            );
            eventBus.publicar(new AlarmeReconhecido(
                Instant.now(),
                alarmeId,
                operador,
                justificativa
            ));
            return true;
        }
        return false;
    }

    public synchronized boolean resolverAlarme(String alarmeId, String responsavel, String solucao) {
        Optional<Alarme> encontrado = alarmes.stream()
            .filter(a -> a.getId().equalsIgnoreCase(alarmeId) && a.isReconhecido())
            .findFirst();
        if (encontrado.isPresent()) {
            Alarme a = encontrado.get();
            a.resolver(responsavel, solucao);
            if (registro != null) {
                registro.atualizarResolucao(a);
            }
            System.out.printf(
                Locale.ROOT,
                "[ALARME RESOLVIDO] %s por %s: %s%n",
                alarmeId,
                responsavel,
                solucao
            );
            eventBus.publicar(new AlarmeResolvido(
                Instant.now(),
                alarmeId,
                responsavel,
                solucao
            ));
            return true;
        }
        return false;
    }

    public synchronized List<Alarme> consultarAlarmes() {
        return List.copyOf(alarmes);
    }

    public synchronized List<Alarme> consultarAlarmesPendentes() {
        return alarmes.stream()
            .filter(a -> !a.isResolvido())
            .toList();
    }

    public synchronized boolean temAlarmePendente() {
        return alarmes.stream().anyMatch(a -> !a.isResolvido());
    }

    public synchronized boolean temAlarmeCriticoAtivo() {
        return alarmes.stream()
            .anyMatch(a -> a.isAtivo() && a.getSeveridade() == SeveridadeAlarme.CRITICA);
    }
}
