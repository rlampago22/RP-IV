package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.controlereator.ReatorFacade;

import java.io.IOException;

/**
 * {@code POST /api/alarmes/{id}/reconhecer} e {@code POST /api/alarmes/{id}/resolver}.
 * O ciclo ATIVO → RECONHECIDO → RESOLVIDO é decidido pela {@link AlarmeFacade}; aqui só se traduz
 * a resposta dela em HTTP: 200, 409 (transição inválida) ou 404 (alarme inexistente).
 */
final class AlarmeHandler implements RecursoHttp {
    private static final String OPERADOR_PADRAO = "Operador de Reator (UI Web)";
    private static final String RESPONSAVEL_PADRAO = "Engenheiro de Turno (UI Web)";

    private final EstadoAgregador estado;
    private final AlarmeFacade alarmes;
    private final ReatorFacade principal;

    AlarmeHandler(EstadoAgregador estado, AlarmeFacade alarmes, ReatorFacade principal) {
        this.estado = estado;
        this.alarmes = alarmes;
        this.principal = principal;
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador
            .post("/api/alarmes/([^/]+)/reconhecer", this::reconhecer)
            .post("/api/alarmes/([^/]+)/resolver", this::resolver);
    }

    private void reconhecer(Requisicao requisicao) throws IOException {
        String alarmeId = requisicao.trechoDoCaminho(1);
        String operador = requisicao.campoDoCorpo("operador", OPERADOR_PADRAO);
        String justificativa = requisicao.campoDoCorpo("justificativa", "Reconhecido via T01 Overview");
        boolean ok = alarmes.reconhecerAlarme(alarmeId, operador, justificativa);
        responder(requisicao, ok, alarmeId);
    }

    /** Ao resolver, o sensor de origem volta ao valor normal (o alarme não reaparece na hora). */
    private void resolver(Requisicao requisicao) throws IOException {
        String alarmeId = requisicao.trechoDoCaminho(1);
        String responsavel = requisicao.campoDoCorpo("operador", RESPONSAVEL_PADRAO);
        if (RESPONSAVEL_PADRAO.equals(responsavel)) {
            responsavel = requisicao.campoDoCorpo("responsavel", responsavel);
        }
        String solucao = requisicao.campoDoCorpo("solucao", "Parametros normalizados via T01 Overview");
        Long sensorDoAlarme = alarmes.consultarAlarmes().stream()
            .filter(a -> a.getId().equalsIgnoreCase(alarmeId))
            .map(a -> a.getOrigem().sensorId())
            .findFirst()
            .orElse(null);
        boolean ok = alarmes.resolverAlarme(alarmeId, responsavel, solucao);
        if (ok && sensorDoAlarme != null) {
            CenariosMedicao.normalizarSensor(principal, sensorDoAlarme);
        }
        responder(requisicao, ok, alarmeId);
    }

    private void responder(Requisicao requisicao, boolean ok, String alarmeId) throws IOException {
        requisicao.responderJson(ok ? 200 : statusDaFalha(alarmeId), EstadoJson.escrever(estado.snapshot()));
    }

    private int statusDaFalha(String alarmeId) {
        boolean existe = alarmes.consultarAlarmes().stream()
            .anyMatch(alarme -> alarme.getId().equalsIgnoreCase(alarmeId));
        return existe ? 409 : 404;
    }
}
