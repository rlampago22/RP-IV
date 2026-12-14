package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.segurancaacesso.AcessoFacade;
import br.edu.unipampa.usina.segurancaacesso.RegistroAcesso;

import java.io.IOException;

/**
 * RF08: {@code POST /api/acesso/solicitar} e {@code GET /api/acesso/registros}.
 * Sem {@link AcessoFacade} configurada, as duas rotas respondem 503.
 */
final class AcessoHandler implements RecursoHttp {
    private final AcessoFacade acesso;

    AcessoHandler(AcessoFacade acesso) {
        this.acesso = acesso;
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador
            .post("/api/acesso/solicitar", this::solicitar)
            .get("/api/acesso/registros", this::registros);
    }

    private void solicitar(Requisicao requisicao) throws IOException {
        if (indisponivel(requisicao)) {
            return;
        }
        String credencial = requisicao.campoDoCorpo("credencial", "");
        String area = requisicao.campoDoCorpo("area", "");
        RegistroAcesso registro = acesso.solicitarAcesso(credencial, area);
        requisicao.responderJson(200, AcessoJson.registro(registro));
    }

    private void registros(Requisicao requisicao) throws IOException {
        if (indisponivel(requisicao)) {
            return;
        }
        requisicao.responderJson(200, AcessoJson.lista(acesso.listarRegistros()));
    }

    private boolean indisponivel(Requisicao requisicao) throws IOException {
        if (acesso != null) {
            return false;
        }
        requisicao.responderJson(503, Json.erro("modulo de acesso indisponivel"));
        return true;
    }
}
