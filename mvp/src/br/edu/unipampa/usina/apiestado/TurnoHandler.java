package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;

import java.io.IOException;
import java.util.List;

/**
 * {@code POST /api/turno?operador=...&papeis=...} declara quem está de serviço, para o histórico
 * registrar o operador junto das medições; {@code POST /api/turno/liberar} encerra o turno.
 *
 * <p>A origem é <b>sempre</b> {@code DECLARADO_PELA_UI}: esta rota não valida sessão nenhuma
 * (a autenticação roda em outro processo), então ela não pode ter o poder de afirmar
 * {@code SESSAO_VALIDADA} — senão um {@code curl} se passaria por identidade verificada.
 */
final class TurnoHandler implements RecursoHttp {
    private final OperadorDeServico operadorDeServico;

    TurnoHandler(OperadorDeServico operadorDeServico) {
        this.operadorDeServico = operadorDeServico;
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador
            .post("/api/turno", this::identificar)
            .post("/api/turno/liberar", this::liberar);
    }

    private void identificar(Requisicao requisicao) throws IOException {
        String nome = requisicao.parametro("operador");
        if (nome == null) {
            requisicao.responderJson(400, Json.erro("informe o parametro operador"));
            return;
        }
        operadorDeServico.identificar(
            nome,
            papeis(requisicao.parametro("papeis")),
            OperadorDeServico.Origem.DECLARADO_PELA_UI
        );
        requisicao.responderJson(200, TurnoJson.escrever(operadorDeServico));
    }

    private void liberar(Requisicao requisicao) throws IOException {
        operadorDeServico.liberar();
        requisicao.responderJson(200, TurnoJson.escrever(operadorDeServico));
    }

    private static List<String> papeis(String valor) {
        if (valor == null) {
            return List.of();
        }
        return List.of(valor.split("[|,]"));
    }
}
