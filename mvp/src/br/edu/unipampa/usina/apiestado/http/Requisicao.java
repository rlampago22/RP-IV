package br.edu.unipampa.usina.apiestado.http;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;

/**
 * Requisição já roteada, entregue às ações do {@link RoteadorHttp}. Esconde o
 * {@link HttpExchange}: as ações leem parâmetros e corpo e escolhem a resposta, sem lidar com
 * cabeçalhos, bytes ou streams.
 */
public final class Requisicao {
    private final HttpExchange exchange;
    private final Matcher trechos;
    private Map<String, String> parametros;
    private String corpo;
    private boolean respondida;

    Requisicao(HttpExchange exchange, Matcher trechos) {
        this.exchange = exchange;
        this.trechos = trechos;
    }

    /** Grupo {@code n} da expressão regular da rota (ex.: o id em {@code /api/alarmes/([^/]+)/...}). */
    public String trechoDoCaminho(int grupo) {
        return trechos.group(grupo);
    }

    /** Parâmetro da query string; {@code null} se ausente ou em branco. */
    public String parametro(String nome) {
        return parametros().get(nome);
    }

    /** Cabeçalho da requisição (ex.: {@code Cookie}); {@code null} se ausente. */
    public String cabecalho(String nome) {
        return exchange.getRequestHeaders().getFirst(nome);
    }

    public Map<String, String> parametros() {
        if (parametros == null) {
            parametros = ParametrosHttp.daQuery(exchange.getRequestURI().getRawQuery());
        }
        return parametros;
    }

    /** Campo texto do corpo JSON; {@code padrao} se ausente ou vazio. */
    public String campoDoCorpo(String campo, String padrao) throws IOException {
        if (corpo == null) {
            corpo = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        }
        return ParametrosHttp.campoJson(corpo, campo, padrao);
    }

    boolean respondida() {
        return respondida;
    }

    public void responderJson(int status, String corpoJson) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        enviar(status, corpoJson.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Devolve um arquivo para download. O BOM UTF-8 faz o Excel reconhecer a codificação — sem
     * ele, nomes de operador acentuados (ex.: "Supervisão Central") saem corrompidos na planilha.
     */
    public void responderCsv(String nomeArquivo, String csv) throws IOException {
        byte[] conteudo = csv.getBytes(StandardCharsets.UTF_8);
        byte[] comBom = new byte[conteudo.length + 3];
        comBom[0] = (byte) 0xEF;
        comBom[1] = (byte) 0xBB;
        comBom[2] = (byte) 0xBF;
        System.arraycopy(conteudo, 0, comBom, 3, conteudo.length);
        exchange.getResponseHeaders().add("Content-Type", "text/csv; charset=utf-8");
        exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"" + nomeArquivo + "\"");
        enviar(200, comBom);
    }

    private void enviar(int status, byte[] bytes) throws IOException {
        respondida = true;
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream saida = exchange.getResponseBody()) {
            saida.write(bytes);
        }
    }
}
