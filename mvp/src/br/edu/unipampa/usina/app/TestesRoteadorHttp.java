package br.edu.unipampa.usina.app;

import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.alarmes.AlarmeFactory;
import br.edu.unipampa.usina.alarmes.AvaliadorFaixaSegura;
import br.edu.unipampa.usina.apiestado.ApiEstadoHttpServer;
import br.edu.unipampa.usina.apiestado.EstadoAgregador;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.controlereator.ReatorFacade;
import br.edu.unipampa.usina.controlereator.Sensor;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;
import br.edu.unipampa.usina.historicooperacional.RegistroHistorico;
import br.edu.unipampa.usina.infraestruturaeventos.EventBus;
import br.edu.unipampa.usina.persistencia.ConexaoBanco;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * #111 — Front Controller da API do núcleo: CORS, preflight, 404/405/500 e as respostas de erro
 * dos handlers por recurso, que antes eram repetidas em cada {@code tratarXxx}.
 */
public final class TestesRoteadorHttp {
    private static final HttpClient CLIENTE = HttpClient.newHttpClient();

    private TestesRoteadorHttp() {}

    public static void main(String[] args) throws Exception {
        testarApiCompleta();
        testarRoteadorIsolado();
        System.out.println("[SUCESSO] Testes do roteador HTTP (#111) passaram com 100% de exito!");
    }

    private static void testarApiCompleta() throws Exception {
        EventBus eventBus = new EventBus();
        EstadoAgregador estado = new EstadoAgregador(eventBus);
        AlarmeFacade alarmes = new AlarmeFacade(eventBus, new AvaliadorFaixaSegura(), new AlarmeFactory());
        ReatorFacade reator = new ReatorFacade(eventBus);
        reator.registrarSensor(new Sensor(1L, "TEMPERATURA", "Celsius", 0.0, 350.0, 20.0, 325.0));
        RegistroHistorico historico =
            new RegistroHistorico(ConexaoBanco.emMemoria("testes-roteador-" + System.nanoTime()));

        int porta = obterPortaLivre();
        ApiEstadoHttpServer servidor =
            new ApiEstadoHttpServer(estado, alarmes, reator, null, historico, new OperadorDeServico(), porta);
        servidor.iniciar();
        String base = "http://localhost:" + porta;
        try {
            HttpResponse<String> preflightGet = enviar("OPTIONS", base + "/api/estado");
            exigir(preflightGet.statusCode() == 204, "ROT-01: preflight de GET responde 204.");
            exigir(cabecalho(preflightGet, "Access-Control-Allow-Origin").equals("*"),
                "ROT-01: preflight libera qualquer origem.");
            exigir(cabecalho(preflightGet, "Access-Control-Allow-Methods").equals("GET, OPTIONS"),
                "ROT-01: preflight de /api/estado anuncia GET, OPTIONS.");

            HttpResponse<String> preflightPost = enviar("OPTIONS", base + "/api/alarmes/ALM-1/reconhecer");
            exigir(preflightPost.statusCode() == 204
                    && cabecalho(preflightPost, "Access-Control-Allow-Methods").equals("POST, OPTIONS"),
                "ROT-02: preflight de rota com id anuncia POST, OPTIONS.");

            HttpResponse<String> metodoErrado = enviar("POST", base + "/api/estado");
            exigir(metodoErrado.statusCode() == 405
                    && metodoErrado.body().equals("{\"erro\":\"metodo nao suportado\"}"),
                "ROT-03: metodo errado em rota conhecida responde 405.");
            exigir(cabecalho(metodoErrado, "Access-Control-Allow-Origin").equals("*"),
                "ROT-03: o 405 tambem leva CORS (o navegador consegue ler o erro).");
            exigir(enviar("GET", base + "/api/cenarios/normal").statusCode() == 405,
                "ROT-03: GET em rota de cenario responde 405.");

            HttpResponse<String> inexistente = enviar("GET", base + "/api/nao-existe");
            exigir(inexistente.statusCode() == 404 && inexistente.body().contains("rota nao encontrada"),
                "ROT-04: rota desconhecida responde 404 em JSON.");
            exigir(cabecalho(inexistente, "Access-Control-Allow-Origin").equals("*"),
                "ROT-04: o 404 tambem leva CORS.");
            exigir(enviar("POST", base + "/api/alarmes/ALM-1/apagar").statusCode() == 404,
                "ROT-04: acao de alarme desconhecida responde 404.");

            HttpResponse<String> barraFinal = enviar("GET", base + "/api/estado/");
            exigir(barraFinal.statusCode() == 200 && barraFinal.body().contains("\"status\""),
                "ROT-05: /api/estado/ (barra final) e a mesma rota de /api/estado.");

            HttpResponse<String> cenarioDesconhecido = enviar("POST", base + "/api/cenarios/explosao");
            exigir(cenarioDesconhecido.statusCode() == 400
                    && cenarioDesconhecido.body().equals("{\"erro\":\"cenario desconhecido: explosao\"}"),
                "ROT-06: cenario desconhecido responde 400.");

            HttpResponse<String> reatorDesconhecido = enviar("POST", base + "/api/cenarios/normal?reator=R-99");
            exigir(reatorDesconhecido.statusCode() == 404 && reatorDesconhecido.body().contains("R-99"),
                "ROT-07: cenario em reator desconhecido responde 404.");

            exigir(enviar("GET", base + "/api/acesso/registros").statusCode() == 503,
                "ROT-08: acesso sem modulo configurado responde 503.");
            exigir(enviar("GET", base + "/api/auditoria/integridade").statusCode() == 503,
                "ROT-08: auditoria sem registro configurado responde 503.");

            HttpResponse<String> turnoSemOperador = enviar("POST", base + "/api/turno");
            exigir(turnoSemOperador.statusCode() == 400 && turnoSemOperador.body().contains("operador"),
                "ROT-09: turno sem operador responde 400.");

            HttpResponse<String> filtroInvalido = enviar("GET", base + "/api/historico?temperaturaMin=quente");
            exigir(filtroInvalido.statusCode() == 400 && filtroInvalido.body().contains("temperaturaMin"),
                "ROT-10: filtro de historico invalido responde 400 dizendo o parametro.");
            exigir(enviar("GET", base + "/api/historico/dias?de=ontem").statusCode() == 400,
                "ROT-10: o mesmo vale para /api/historico/dias.");

            HttpResponse<String> csv = enviar("GET", base + "/api/historico/exportar");
            exigir(csv.statusCode() == 200
                    && cabecalho(csv, "Content-Type").startsWith("text/csv")
                    && cabecalho(csv, "Content-Disposition").contains("historico-operacional-"),
                "ROT-11: exportacao continua devolvendo CSV para download.");
        } finally {
            servidor.parar();
        }
    }

    /** O roteador sozinho, sem o domínio: grupos do caminho e falha inesperada na ação. */
    private static void testarRoteadorIsolado() throws Exception {
        RoteadorHttp roteador = new RoteadorHttp()
            .get("/api/eco/([^/]+)", requisicao ->
                requisicao.responderJson(200, "{\"eco\":\"" + requisicao.trechoDoCaminho(1) + "\"}"))
            .get("/api/quebra", requisicao -> {
                throw new IllegalStateException("falha simulada");
            });
        int porta = obterPortaLivre();
        HttpServer servidor = HttpServer.create(new InetSocketAddress(porta), 0);
        servidor.createContext("/api/", roteador);
        servidor.start();
        String base = "http://localhost:" + porta;
        try {
            HttpResponse<String> eco = enviar("GET", base + "/api/eco/R-03");
            exigir(eco.statusCode() == 200 && eco.body().equals("{\"eco\":\"R-03\"}"),
                "ROT-12: a acao recebe o trecho capturado do caminho.");

            HttpResponse<String> quebra = enviar("GET", base + "/api/quebra");
            exigir(quebra.statusCode() == 500 && quebra.body().contains("falha interna"),
                "ROT-13: excecao na acao vira 500 em JSON, sem derrubar a conexao.");

            exigir(enviar("GET", base + "/api/eco/R-03").statusCode() == 200,
                "ROT-13: o servidor continua respondendo depois da falha.");
        } finally {
            servidor.stop(0);
        }
    }

    private static HttpResponse<String> enviar(String metodo, String url) throws IOException, InterruptedException {
        HttpRequest requisicao = HttpRequest.newBuilder(URI.create(url))
            .method(metodo, HttpRequest.BodyPublishers.noBody())
            .build();
        return CLIENTE.send(requisicao, HttpResponse.BodyHandlers.ofString());
    }

    private static String cabecalho(HttpResponse<String> resposta, String nome) {
        return resposta.headers().firstValue(nome).orElse("");
    }

    private static int obterPortaLivre() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void exigir(boolean condicao, String mensagem) {
        if (!condicao) {
            throw new AssertionError(mensagem);
        }
        System.out.println("[OK] " + mensagem);
    }
}
