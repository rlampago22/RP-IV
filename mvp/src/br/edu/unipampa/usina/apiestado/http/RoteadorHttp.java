package br.edu.unipampa.usina.apiestado.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Front Controller da API do núcleo (#111): um único {@link HttpHandler} recebe todas as
 * requisições, escolhe a rota pelo caminho e pelo método e delega para a ação registrada.
 *
 * <p>O que antes cada {@code tratarXxx} repetia fica aqui, uma vez só:
 * <ul>
 *   <li>cabeçalhos CORS, com os métodos aceitos <b>naquele</b> caminho;</li>
 *   <li>preflight {@code OPTIONS} → 204;</li>
 *   <li>caminho conhecido com método errado → 405;</li>
 *   <li>caminho desconhecido → 404;</li>
 *   <li>exceção não tratada na ação → 500 em JSON, em vez de derrubar a conexão.</li>
 * </ul>
 *
 * <p>As rotas são registradas por {@link RecursoHttp} (Route Registry); o caminho é uma expressão
 * regular inteira, e os grupos dela ficam disponíveis em {@link Requisicao#trechoDoCaminho(int)}.
 */
public final class RoteadorHttp implements HttpHandler {

    /** Command de uma rota: recebe a requisição já validada (caminho, método e CORS). */
    @FunctionalInterface
    public interface Acao {
        void tratar(Requisicao requisicao) throws IOException;
    }

    private record Rota(String metodo, Pattern caminho, Acao acao) {}

    private final List<Rota> rotas = new ArrayList<>();

    public RoteadorHttp get(String caminho, Acao acao) {
        return registrar("GET", caminho, acao);
    }

    public RoteadorHttp post(String caminho, Acao acao) {
        return registrar("POST", caminho, acao);
    }

    public RoteadorHttp registrar(RecursoHttp recurso) {
        recurso.registrarRotas(this);
        return this;
    }

    private synchronized RoteadorHttp registrar(String metodo, String caminho, Acao acao) {
        rotas.add(new Rota(metodo, Pattern.compile("^" + caminho + "$"), acao));
        return this;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            despachar(exchange);
        } finally {
            exchange.close();
        }
    }

    private void despachar(HttpExchange exchange) throws IOException {
        String caminho = normalizar(exchange.getRequestURI().getPath());
        String metodo = exchange.getRequestMethod().toUpperCase();

        Set<String> metodosDoCaminho = new LinkedHashSet<>();
        Rota escolhida = null;
        Matcher trechos = null;
        for (Rota rota : rotasRegistradas()) {
            Matcher matcher = rota.caminho().matcher(caminho);
            if (!matcher.matches()) {
                continue;
            }
            metodosDoCaminho.add(rota.metodo());
            if (escolhida == null && rota.metodo().equals(metodo)) {
                escolhida = rota;
                trechos = matcher;
            }
        }

        Requisicao requisicao = new Requisicao(exchange, trechos);
        adicionarCors(exchange, metodosDoCaminho);
        if (metodosDoCaminho.isEmpty()) {
            requisicao.responderJson(404, "{\"erro\":\"rota nao encontrada\"}");
            return;
        }
        if ("OPTIONS".equals(metodo)) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }
        if (escolhida == null) {
            requisicao.responderJson(405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }

        try {
            escolhida.acao().tratar(requisicao);
        } catch (RuntimeException | IOException falha) {
            System.err.println("[API ESTADO] Falha em " + metodo + " " + caminho + ": " + falha);
            if (!requisicao.respondida()) {
                requisicao.responderJson(500, "{\"erro\":\"falha interna ao tratar a requisicao\"}");
            }
        }
    }

    private synchronized List<Rota> rotasRegistradas() {
        return List.copyOf(rotas);
    }

    /** {@code /api/estado/} e {@code /api/estado} são a mesma rota. */
    private static String normalizar(String caminho) {
        if (caminho.length() > 1 && caminho.endsWith("/")) {
            return caminho.substring(0, caminho.length() - 1);
        }
        return caminho;
    }

    private static void adicionarCors(HttpExchange exchange, Set<String> metodosDoCaminho) {
        List<String> permitidos = new ArrayList<>(metodosDoCaminho);
        if (permitidos.isEmpty()) {
            permitidos.add("GET");
        }
        permitidos.add("OPTIONS");
        exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().add("Access-Control-Allow-Methods", String.join(", ", permitidos));
        exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");
    }
}
