package br.edu.unipampa.usina.app.ui;

import br.edu.unipampa.usina.alarmes.Alarme;
import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.alarmes.AlarmeFactory;
import br.edu.unipampa.usina.alarmes.AvaliadorFaixaSegura;
import br.edu.unipampa.usina.auditorialogs.AuditoriaSubscriber;
import br.edu.unipampa.usina.auditorialogs.RegistroAuditoria;
import br.edu.unipampa.usina.controlereator.ReatorFacade;
import br.edu.unipampa.usina.controlereator.Sensor;
import br.edu.unipampa.usina.infraestruturaeventos.EventBus;
import br.edu.unipampa.usina.infraestruturaeventos.EventoDominio;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Coordena o {@link EventBus} e as fachadas de domínio (reator, alarmes, auditoria) para a
 * Central de Supervisão Swing. A tela ({@code SistemaMvpUI} e seus painéis) só chama estas
 * operações e desenha o que recebe de volta — nenhuma regra de negócio mora na UI, seguindo
 * a migração MVC/MVP descrita em {@code docs/marco2/04-padroes-projeto.md}, seção 5.
 */
public final class ControladorCentral {
    public static final long SENSOR_TEMPERATURA = 1L;
    public static final long SENSOR_PRESSAO = 2L;
    public static final long SENSOR_RADIACAO = 3L;
    public static final long SENSOR_FLUXO_RESFRIAMENTO = 4L;

    private final EventBus eventBus = new EventBus();
    private final RegistroAuditoria auditoria = RegistroAuditoria.abrirPadrao();
    private final AlarmeFacade alarmes;
    private final ReatorFacade reator;

    public ControladorCentral() {
        new AuditoriaSubscriber(eventBus, auditoria);
        alarmes = new AlarmeFacade(eventBus, new AvaliadorFaixaSegura(), new AlarmeFactory());
        reator = new ReatorFacade(eventBus);

        // Registro dos 4 sensores exigidos pelo RF-1/UC01, com limites seguros e faixas de
        // atenção preventiva (mesmos valores de antes da extração).
        reator.registrarSensor(new Sensor(SENSOR_TEMPERATURA, "TEMPERATURA", "Celsius", 0.0, 350.0, 20.0, 320.0));
        reator.registrarSensor(new Sensor(SENSOR_PRESSAO, "PRESSAO", "bar", 0.0, 160.0, 10.0, 150.0));
        reator.registrarSensor(new Sensor(SENSOR_RADIACAO, "RADIACAO", "mSv/h", 0.0, 5.0, 0.1, 4.0));
        reator.registrarSensor(new Sensor(SENSOR_FLUXO_RESFRIAMENTO, "FLUXO_RESFRIAMENTO", "m3/h", 500.0, 1500.0, 600.0, 1400.0));
    }

    public void assinarEventos(Consumer<EventoDominio> ouvinte) {
        eventBus.assinarTodos(ouvinte::accept);
    }

    /** @throws RuntimeException se alguma leitura violar a validação da fachada do reator. */
    public void registrarLeituras(double temperatura, double pressao, double radiacao, double fluxoResfriamento) {
        reator.receberLeitura(SENSOR_TEMPERATURA, temperatura);
        reator.receberLeitura(SENSOR_PRESSAO, pressao);
        reator.receberLeitura(SENSOR_RADIACAO, radiacao);
        reator.receberLeitura(SENSOR_FLUXO_RESFRIAMENTO, fluxoResfriamento);
    }

    public void simularFalhaSensor(long sensorId, String motivo) {
        reator.simularFalhaSensor(sensorId, motivo);
    }

    public List<Alarme> alarmesPendentes() {
        return alarmes.consultarAlarmesPendentes();
    }

    public void reconhecerAlarmesPendentes(String operador, String nota) {
        for (Alarme a : alarmes.consultarAlarmesPendentes()) {
            if (a.isAtivo()) {
                alarmes.reconhecerAlarme(a.getId(), operador, nota);
            }
        }
    }

    public void resolverAlarmesPendentes(String operador, String nota) {
        for (Alarme a : alarmes.consultarAlarmesPendentes()) {
            alarmes.resolverAlarme(a.getId(), operador, nota);
        }
    }

    public Metricas calcularMetricas() {
        return new Metricas(
            reator.consultarHistorico().size(),
            alarmes.consultarAlarmes().size(),
            auditoria.consultar().size(),
            auditoria.verificarIntegridade(),
            alarmes.temAlarmePendente(),
            alarmes.temAlarmeCriticoAtivo()
        );
    }

    public boolean possuiTrilhaAuditoria() {
        return !auditoria.consultar().isEmpty();
    }

    public Path exportarAuditoria(Path destino) throws IOException {
        return auditoria.exportar(destino);
    }

    /** Estado agregado que a tela precisa para atualizar KPIs e o badge de status. */
    public record Metricas(
        int totalMedicoes,
        int totalAlarmes,
        int totalAuditoria,
        boolean integridadeOk,
        boolean temAlarmePendente,
        boolean temAlarmeCriticoAtivo
    ) {}
}
