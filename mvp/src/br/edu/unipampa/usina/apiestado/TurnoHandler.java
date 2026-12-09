package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.apiestado.http.RecursoHttp;
import br.edu.unipampa.usina.apiestado.http.Requisicao;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * {@code POST /api/turno?operador=...&papeis=...} declara quem está de serviço, para o histórico
 * registrar o operador junto das medições; {@code POST /api/turno/liberar} encerra o turno.
 *
 * <p>A origem é <b>sempre</b> {@code DECLARADO_PELA_UI}: esta rota não valida sessão nenhuma
 * (a autenticação roda em outro processo), então ela não pode ter o poder de afirmar
 * {@code SESSAO_VALIDADA} — senão um {@code curl} se passaria por identidade verificada.
 *
 * <p>Issue #115 — {@code POST /api/turno/sessao} é a rota que valida de verdade: confirma na
 * Central (ver {@link ValidadorSessao}) quem é o dono do cookie e só então assume o turno como
 * {@code SESSAO_VALIDADA}. 503 sem validador configurado, 401 sem sessão válida, 403 para perfil
 * fora da operação.
 */
final class TurnoHandler implements RecursoHttp {
    private static final Set<String> PAPEIS_DA_CENTRAL =
        Set.of("OPERADOR_REATOR", "SUPERVISAO_CENTRAL", "ADMINISTRADOR_SISTEMA");

    private final OperadorDeServico operadorDeServico;
    private volatile ValidadorSessao validadorSessao;

    TurnoHandler(OperadorDeServico operadorDeServico) {
        this.operadorDeServico = operadorDeServico;
    }

    void usarValidadorSessao(ValidadorSessao validador) {
        this.validadorSessao = validador;
    }

    @Override
    public void registrarRotas(RoteadorHttp roteador) {
        roteador
            .post("/api/turno", this::identificar)
            .post("/api/turno/liberar", this::liberar)
            .postComCredenciais("/api/turno/sessao", this::sessao);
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

    private void sessao(Requisicao requisicao) throws IOException {
        ValidadorSessao validador = validadorSessao;
        if (validador == null) {
            requisicao.responderJson(503, Json.erro("validacao de sessao nao configurada"));
            return;
        }
        Optional<ValidadorSessao.Sessao> sessao;
        try {
            sessao = validador.validar(requisicao.cabecalho("Cookie"));
        } catch (IOException centralFora) {
            requisicao.responderJson(503, Json.erro("Central indisponivel: " + centralFora.getMessage()));
            return;
        }
        if (sessao.isEmpty()) {
            requisicao.responderJson(401, Json.erro("sessao da Central ausente ou expirada"));
            return;
        }
        ValidadorSessao.Sessao dono = sessao.get();
        if (dono.papeis().stream().noneMatch(PAPEIS_DA_CENTRAL::contains)) {
            requisicao.responderJson(403, Json.erro("perfil sem turno na operacao"));
            return;
        }
        operadorDeServico.identificar(dono.nome(), dono.papeis(), OperadorDeServico.Origem.SESSAO_VALIDADA);
        requisicao.responderJson(200, TurnoJson.escrever(operadorDeServico));
    }

    private static List<String> papeis(String valor) {
        if (valor == null) {
            return List.of();
        }
        return List.of(valor.split("[|,]"));
    }
}
