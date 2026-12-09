package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;

import java.io.IOException;

/** {@code GET /api/estado} e {@code POST /api/tempo-real/{iniciar|pausar}}. */
final class EstadoHandler implements RecursoHttp {
    private final EstadoAgregador estado;
    private final BloqueioContingencia bloqueio;

    EstadoHandler(EstadoAgregador estado, BloqueioContingencia bloqueio) {
        this.estado = estado;
        this.bloqueio = bloqueio;
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador
            .get("/api/estado", this::estado)
            .post("/api/tempo-real/iniciar", requisicao -> tempoReal(requisicao, true))
            .post("/api/tempo-real/pausar", requisicao -> tempoReal(requisicao, false));
    }

    private void estado(Requisicao requisicao) throws IOException {
        requisicao.responderJson(200, EstadoJson.escrever(estado.snapshot()));
    }

    /** Ligar o tempo real é recusado durante a contingência; pausar sempre é aceito. */
    private void tempoReal(Requisicao requisicao, boolean ativo) throws IOException {
        if (!estado.definirTempoReal(ativo)) {
            bloqueio.responder(requisicao);
            return;
        }
        estado(requisicao);
    }
}
