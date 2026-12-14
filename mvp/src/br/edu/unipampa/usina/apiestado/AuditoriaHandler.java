package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.auditorialogs.RegistroAuditoria;

import java.io.IOException;

/**
 * T04: {@code GET /api/auditoria/integridade} recalcula a cadeia SHA-256 gravada na
 * tabela {@code nucleo.auditoria_evento} do banco e informa se está íntegra.
 * Sem {@link RegistroAuditoria} configurado, responde 503.
 */
final class AuditoriaHandler implements RecursoHttp {
    private final RegistroAuditoria auditoria;

    AuditoriaHandler(RegistroAuditoria auditoria) {
        this.auditoria = auditoria;
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador.get("/api/auditoria/integridade", this::integridade);
    }

    private void integridade(Requisicao requisicao) throws IOException {
        if (auditoria == null) {
            requisicao.responderJson(503, Json.erro("auditoria nao configurada"));
            return;
        }
        boolean integra = auditoria.verificarIntegridade();
        var entradas = auditoria.consultar();
        String ultimoHash = entradas.isEmpty() ? "" : entradas.get(entradas.size() - 1).hashCurto();
        requisicao.responderJson(200, AuditoriaJson.integridade(integra, entradas.size(), ultimoHash));
    }
}
