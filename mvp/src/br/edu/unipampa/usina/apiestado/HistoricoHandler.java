package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.historicooperacional.FiltroHistorico;
import br.edu.unipampa.usina.historicooperacional.RegistroHistorico;
import br.edu.unipampa.usina.historicooperacional.ResumoOperacional;
import br.edu.unipampa.usina.historicooperacional.SnapshotOperacional;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Histórico operacional: {@code GET /api/historico} (RF16, consulta filtrada),
 * {@code GET /api/historico/dias} (resumo por dia e operador),
 * {@code GET /api/historico/resumo} (RF16/#115, resumo do período: temperatura, tempo por
 * status, ocorrências e turnos) e {@code GET /api/historico/exportar} (RF17, CSV). Filtro
 * inválido → 400.
 */
final class HistoricoHandler implements RecursoHttp {
    /** Fuso do relatório de operação: o dia do histórico é o dia local, não o dia UTC. */
    private static final ZoneId FUSO_OPERACAO = ZoneId.of("America/Sao_Paulo");

    private final RegistroHistorico historico;

    HistoricoHandler(RegistroHistorico historico) {
        this.historico = historico;
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador
            .get("/api/historico", comFiltroValidado(this::consultar))
            .get("/api/historico/dias", comFiltroValidado(this::dias))
            .get("/api/historico/resumo", comFiltroValidado(this::resumo))
            .get("/api/historico/exportar", comFiltroValidado(this::exportar));
    }

    private void consultar(Requisicao requisicao) throws IOException {
        FiltroHistorico filtro = ParametrosHistorico.filtro(requisicao.parametros());
        int limite = ParametrosHistorico.limite(requisicao.parametros());
        requisicao.responderJson(200, HistoricoJson.escrever(historico.consultar(filtro, limite), filtro));
    }

    /** Um resumo por (dia local + operador), para o primeiro nível do T06. */
    private void dias(Requisicao requisicao) throws IOException {
        FiltroHistorico filtro = ParametrosHistorico.filtro(requisicao.parametros());
        requisicao.responderJson(200, HistoricoJson.escreverDias(
            historico.agruparPorDia(filtro, FUSO_OPERACAO), filtro, FUSO_OPERACAO));
    }

    /** Issue #115 — resumo do período (temperatura, tempo por status, ocorrências e turnos). */
    private void resumo(Requisicao requisicao) throws IOException {
        FiltroHistorico filtro = ParametrosHistorico.filtro(requisicao.parametros());
        requisicao.responderJson(200, HistoricoJson.escreverResumo(
            ResumoOperacional.calcular(historico.exportar(filtro)), filtro));
    }

    /** Baixa o recorte filtrado como CSV, no mesmo formato do arquivo persistido. */
    private void exportar(Requisicao requisicao) throws IOException {
        FiltroHistorico filtro = ParametrosHistorico.filtro(requisicao.parametros());
        StringBuilder csv = new StringBuilder(SnapshotOperacional.CABECALHO).append('\n');
        for (SnapshotOperacional registro : historico.exportar(filtro)) {
            csv.append(registro.linhaCsv()).append('\n');
        }
        requisicao.responderCsv(nomeDoArquivo(), csv.toString());
    }

    private static String nomeDoArquivo() {
        return "historico-operacional-"
            + Instant.now().toString().replace(':', '-').replace('.', '-')
            + ".csv";
    }

    private static RoteadorHttp.Acao comFiltroValidado(RoteadorHttp.Acao acao) {
        return requisicao -> {
            try {
                acao.tratar(requisicao);
            } catch (FiltroHistorico.FiltroInvalidoException invalido) {
                requisicao.responderJson(400, Json.erro(invalido.getMessage()));
            }
        };
    }
}
