package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.controlereator.ReatorFacade;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * T05 (#52) + seeds T02 (#50): {@code POST /api/cenarios/{normal|observacao|falha|critico}} e o
 * alias {@code POST /api/demo/anomalia} (roteiro José, #66). Normal/Observação usam
 * {@link CenariosMedicao} (histórico previsível).
 *
 * <p>Sem {@code ?reator=}: comportamento original — reator principal, tempo real pausado.
 * Com {@code ?reator=R-0X}: aplica naquele reator e segura só a simulação dele; os outros
 * reatores continuam atualizando (demonstração do painel de 5 reatores).
 */
final class CenarioHandler implements RecursoHttp {
    private static final List<String> CENARIOS = List.of("normal", "observacao", "falha", "critico");

    private final EstadoAgregador estado;
    private final ReatorFacade principal;
    private final BloqueioContingencia bloqueio;
    /** Trocado inteiro pelo sincronizador do cadastro (#96) enquanto as threads HTTP leem. */
    private volatile Map<String, ReatorFacade> reatoresPorId;
    private volatile Consumer<String> segurarSimulacao = reatorId -> { };

    CenarioHandler(EstadoAgregador estado, ReatorFacade principal, BloqueioContingencia bloqueio) {
        this.estado = estado;
        this.principal = principal;
        this.bloqueio = bloqueio;
        this.reatoresPorId = Map.of(principal.getReatorId(), principal);
    }

    void registrarReatores(Map<String, ReatorFacade> reatores, Consumer<String> segurarSimulacao) {
        this.reatoresPorId = Map.copyOf(reatores);
        this.segurarSimulacao = segurarSimulacao == null ? reatorId -> { } : segurarSimulacao;
    }

    void atualizarReatores(Map<String, ReatorFacade> reatores) {
        this.reatoresPorId = Map.copyOf(reatores);
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador
            .post("/api/cenarios/([^/]+)", this::cenario)
            .post("/api/demo/anomalia", this::anomaliaDemo);
    }

    private void cenario(Requisicao requisicao) throws IOException {
        if (bloqueio.bloqueou(requisicao)) {
            return;
        }
        String cenario = requisicao.trechoDoCaminho(1).toLowerCase();
        if (!CENARIOS.contains(cenario)) {
            requisicao.responderJson(400, Json.erro("cenario desconhecido: " + cenario));
            return;
        }
        ReatorFacade alvo = alvoDoCenario(requisicao);
        if (alvo == null) {
            return;
        }
        switch (cenario) {
            case "normal" -> CenariosMedicao.aplicarNormal(alvo);
            case "observacao" -> CenariosMedicao.aplicarObservacao(alvo);
            case "falha" -> alvo.simularFalhaSensor(
                2L,
                "Falha de comunicacao de telemetria no barramento"
            );
            default -> aplicarAnomaliaCritica(alvo);
        }
        requisicao.responderJson(200, EstadoJson.escrever(estado.snapshot()));
    }

    /** Alias do roteiro José (#66): mesmo efeito de {@code POST /api/cenarios/critico}. */
    private void anomaliaDemo(Requisicao requisicao) throws IOException {
        if (bloqueio.bloqueou(requisicao)) {
            return;
        }
        ReatorFacade alvo = alvoDoCenario(requisicao);
        if (alvo == null) {
            return;
        }
        aplicarAnomaliaCritica(alvo);
        requisicao.responderJson(200, EstadoJson.escrever(estado.snapshot()));
    }

    /**
     * Resolve o reator do cenário e prepara a simulação. Responde 404 e devolve {@code null} se o
     * reator pedido não existe (ex.: desativado no cadastro com o núcleo no ar, #96).
     */
    private ReatorFacade alvoDoCenario(Requisicao requisicao) throws IOException {
        String reatorId = requisicao.parametro("reator");
        if (reatorId == null) {
            estado.definirTempoReal(false);
            return principal;
        }
        ReatorFacade alvo = reatoresPorId.get(reatorId);
        if (alvo == null) {
            requisicao.responderJson(404, Json.erro("reator desconhecido: " + reatorId));
            return null;
        }
        segurarSimulacao.accept(reatorId);
        return alvo;
    }

    /** Temp crítica; fluxo baixo só se o sensor 4 estiver cadastrado (demo completa). */
    private static void aplicarAnomaliaCritica(ReatorFacade alvo) {
        alvo.receberLeitura(1L, 372.0);
        if (alvo.obterSensor(4L) != null) {
            alvo.receberLeitura(4L, 420.0);
        }
    }
}
