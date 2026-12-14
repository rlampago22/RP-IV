package br.edu.unipampa.usina.app;

import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.alarmes.AlarmeFactory;
import br.edu.unipampa.usina.alarmes.AvaliadorFaixaSegura;
import br.edu.unipampa.usina.apiestado.ApiEstadoHttpServer;
import br.edu.unipampa.usina.apiestado.EstadoAgregador;
import br.edu.unipampa.usina.apiestado.ValidadorSessao;
import br.edu.unipampa.usina.controlereator.ReatorFacade;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;
import br.edu.unipampa.usina.historicooperacional.RegistroHistorico;
import br.edu.unipampa.usina.historicooperacional.ResumoOperacional;
import br.edu.unipampa.usina.historicooperacional.SnapshotOperacional;
import br.edu.unipampa.usina.infraestruturaeventos.EventBus;
import br.edu.unipampa.usina.infraestruturaeventos.EventoDominio;
import br.edu.unipampa.usina.persistencia.ConexaoBanco;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Testes HTTP da consulta ao histórico operacional (RF16, fase 2):
 * filtros por período, faixa e operador, combinação E, limite e recusa de critério inválido.
 */
public final class TestesApiHistorico {
    private static final Instant T0 = Instant.parse("2026-10-05T12:00:00Z");

    private TestesApiHistorico() {}

    public static void main(String[] args) throws Exception {
        System.out.println("================================================================================");
        System.out.println(" TESTES HTTP DA CONSULTA AO HISTORICO (RF16 fase 2)");
        System.out.println("================================================================================");

        RegistroHistorico historico =
            new RegistroHistorico(ConexaoBanco.emMemoria("testes-api-historico-" + System.nanoTime()));
        semear(historico);

        EventBus eventBus = new EventBus();
        EstadoAgregador estado = new EstadoAgregador(eventBus);
        AlarmeFacade alarmes = new AlarmeFacade(eventBus, new AvaliadorFaixaSegura(), new AlarmeFactory());
        ReatorFacade reator = new ReatorFacade(eventBus);

        OperadorDeServico operadorDeServico = new OperadorDeServico();
        int porta = obterPortaLivre();
        ApiEstadoHttpServer servidor =
            new ApiEstadoHttpServer(estado, alarmes, reator, null, historico, operadorDeServico, porta);
        servidor.iniciar();

        try {
            HttpClient cliente = HttpClient.newHttpClient();
            String base = "http://localhost:" + porta + "/api/historico";

            // 1. Sem filtro devolve tudo.
            HttpResponse<String> tudo = get(cliente, base);
            exigir(tudo.statusCode() == 200, "Consulta sem filtro deve responder HTTP 200.");
            exigir(tudo.body().contains("\"total\":5"), "Sem filtro, o total deve ser 5.");
            exigir(tudo.body().contains("\"truncado\":false"), "Sem filtro e sem limite, nao deve truncar.");

            // 2. Periodo recorta o intervalo pedido.
            HttpResponse<String> periodo = get(cliente, base
                + "?de=" + T0.plusSeconds(3) + "&ate=" + T0.plusSeconds(9));
            exigir(periodo.body().contains("\"total\":3"),
                "Periodo de 3s a 9s deve devolver 3 registros.");

            // 3. Faixa de um parametro filtra por valor.
            HttpResponse<String> quentes = get(cliente, base + "?temperaturaMin=312");
            exigir(quentes.body().contains("\"total\":2"),
                "Temperatura minima 312 deve devolver 2 registros.");

            // 4. O ponto da modelagem por ciclo: dois parametros combinam com E.
            HttpResponse<String> combinado = get(cliente, base
                + "?temperaturaMin=310&temperaturaMax=313&pressaoMin=154&pressaoMax=156");
            exigir(combinado.statusCode() == 200, "Filtro combinado deve responder HTTP 200.");
            exigir(combinado.body().contains("\"total\":3"),
                "Temperatura 310-313 E pressao 154-156 deve devolver 3 registros.");

            // 5. Operador casa por trecho e ignora caixa.
            HttpResponse<String> porOperador = get(cliente, base + "?operador=ana");
            exigir(porOperador.body().contains("\"total\":2"),
                "Busca por 'ana' deve achar os 2 registros de Ana Operadora.");
            exigir(porOperador.body().contains("\"origemOperador\":\"DECLARADO_PELA_UI\""),
                "A resposta deve expor a origem da identificacao do operador.");

            // 6. Status derivado vem calculado na resposta.
            HttpResponse<String> criticos = get(cliente, base + "?temperaturaMin=320");
            exigir(criticos.body().contains("\"status\":\"CRITICO\""),
                "A resposta deve trazer o status derivado de cada linha.");

            // 7. Limite trunca e avisa.
            HttpResponse<String> limitado = get(cliente, base + "?limite=2");
            exigir(limitado.body().contains("\"total\":5") && limitado.body().contains("\"retornados\":2"),
                "Com limite 2, total deve seguir 5 e retornados ser 2.");
            exigir(limitado.body().contains("\"truncado\":true"),
                "Resultado cortado pelo limite deve marcar truncado.");

            // 8. Criterios invalidos viram 400, nao 500.
            exigir(get(cliente, base + "?temperaturaMin=abc").statusCode() == 400,
                "Faixa nao numerica deve responder HTTP 400.");
            exigir(get(cliente, base + "?de=ontem").statusCode() == 400,
                "Data fora do ISO-8601 deve responder HTTP 400.");
            exigir(get(cliente, base + "?temperaturaMin=320&temperaturaMax=300").statusCode() == 400,
                "Faixa invertida deve responder HTTP 400.");
            exigir(get(cliente, base + "?de=" + T0.plusSeconds(9) + "&ate=" + T0).statusCode() == 400,
                "Periodo invertido deve responder HTTP 400.");

            // 9. Metodo nao suportado.
            HttpResponse<String> post = cliente.send(
                HttpRequest.newBuilder(URI.create(base)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
            exigir(post.statusCode() == 405, "POST em /api/historico deve responder HTTP 405.");

            // 10. Turno: declarar o operador de servico.
            String turno = "http://localhost:" + porta + "/api/turno";
            HttpResponse<String> declarado = post(cliente,
                turno + "?operador=Ana%20Operadora&papeis=OPERADOR_REATOR%7CSUPERVISAO_CENTRAL");
            exigir(declarado.statusCode() == 200, "Declarar turno deve responder HTTP 200.");
            exigir(declarado.body().contains("\"operador\":\"Ana Operadora\""),
                "A resposta deve confirmar o operador declarado.");
            exigir(declarado.body().contains("\"OPERADOR_REATOR\"")
                    && declarado.body().contains("\"SUPERVISAO_CENTRAL\""),
                "A resposta deve confirmar os papeis declarados.");
            exigir(operadorDeServico.nome().equals("Ana Operadora"),
                "O holder deve passar a conhecer o operador de servico.");

            // 11. A rota HTTP nunca pode afirmar sessao validada — so declaracao.
            exigir(declarado.body().contains("\"origem\":\"DECLARADO_PELA_UI\""),
                "A rota deve marcar a origem como DECLARADO_PELA_UI, nunca SESSAO_VALIDADA.");
            exigir(operadorDeServico.origem() == OperadorDeServico.Origem.DECLARADO_PELA_UI,
                "Nenhum parametro da requisicao pode elevar a origem para SESSAO_VALIDADA.");

            // 12. Papeis separados por virgula tambem sao aceitos (forma que o fetch gera sem escape).
            HttpResponse<String> porVirgula = post(cliente,
                turno + "?operador=Bruno%20Rocha&papeis=OPERADOR_REATOR,GUARDA_ACESSO");
            exigir(porVirgula.body().contains("\"OPERADOR_REATOR\"")
                    && porVirgula.body().contains("\"GUARDA_ACESSO\""),
                "Papeis separados por virgula devem ser aceitos.");

            // 13. Sem nome, recusa.
            exigir(post(cliente, turno).statusCode() == 400,
                "Declarar turno sem operador deve responder HTTP 400.");

            // 14. RF17 — exportacao devolve CSV para download, com o mesmo formato do arquivo.
            String exportar = base + "/exportar";
            HttpResponse<String> csv = get(cliente, exportar);
            exigir(csv.statusCode() == 200, "Exportacao deve responder HTTP 200.");
            exigir(csv.headers().firstValue("Content-Type").orElse("").contains("text/csv"),
                "Exportacao deve declarar Content-Type text/csv.");
            exigir(csv.headers().firstValue("Content-Disposition").orElse("").contains("attachment"),
                "Exportacao deve vir como attachment para o navegador baixar.");
            exigir(csv.headers().firstValue("Content-Disposition").orElse("").contains(".csv"),
                "O nome do arquivo deve terminar em .csv.");
            exigir(csv.body().contains(SnapshotOperacional.CABECALHO),
                "O CSV exportado deve usar o mesmo cabecalho do arquivo persistido.");
            exigir(contarLinhas(csv.body()) == 6,
                "Sem filtro, o CSV deve ter cabecalho + 5 registros.");

            // 15. A exportacao respeita o filtro.
            HttpResponse<String> csvFiltrado = get(cliente, exportar + "?temperaturaMin=312");
            exigir(contarLinhas(csvFiltrado.body()) == 3,
                "Com temperatura minima 312, o CSV deve ter cabecalho + 2 registros.");

            // 16. A exportacao ignora o limite da tela: arquivo cortado em silencio seria pior.
            HttpResponse<String> csvComLimite = get(cliente, exportar + "?limite=2");
            exigir(contarLinhas(csvComLimite.body()) == 6,
                "O parametro limite nao deve truncar a exportacao.");

            // 17. Criterio invalido na exportacao tambem vira 400.
            exigir(get(cliente, exportar + "?de=ontem").statusCode() == 400,
                "Exportacao com data invalida deve responder HTTP 400.");

            // 18. Agregacao por dia: uma saida por (dia local + operador).
            HttpResponse<String> dias = get(cliente, base + "/dias");
            exigir(dias.statusCode() == 200, "Agregacao por dia deve responder HTTP 200.");
            exigir(dias.body().contains("\"fusoHorario\":\"America/Sao_Paulo\""),
                "A resposta deve declarar o fuso usado no agrupamento.");
            exigir(dias.body().contains("\"total\":3"),
                "Os 5 registros semeados viram 3 saidas: sem operador, Ana e Bruno.");
            exigir(dias.body().contains("\"operador\":\"Ana Operadora\"")
                    && dias.body().contains("\"operador\":\"Bruno Rocha\""),
                "Cada operador do mesmo dia deve virar uma saida propria.");
            exigir(dias.body().contains("\"piorStatus\":\"CRITICO\""),
                "A saida com alarme ativo deve reportar pior status CRITICO.");
            exigir(dias.body().contains("\"ciclosComAlarme\":1"),
                "A saida do Bruno deve contar 1 ciclo com alarme ativo.");

            // 19. O filtro de operador tambem vale na agregacao.
            HttpResponse<String> diasDaAna = get(cliente, base + "/dias?operador=ana");
            exigir(diasDaAna.body().contains("\"total\":1"),
                "Filtrar a agregacao por operador deve devolver so a saida dele.");

            // 20. Liberar devolve ao estado nao identificado.
            HttpResponse<String> liberado = post(cliente, turno + "/liberar");
            exigir(liberado.statusCode() == 200, "Liberar turno deve responder HTTP 200.");
            exigir(liberado.body().contains("\"origem\":\"NAO_IDENTIFICADO\""),
                "Apos liberar, a origem deve voltar a NAO_IDENTIFICADO.");
            exigir(!operadorDeServico.identificado(),
                "Apos liberar, o holder nao deve ter operador identificado.");

            // 21. Issue #115 — resumo do periodo, sobre o conjunto completo.
            HttpResponse<String> resumo = get(cliente, base + "/resumo");
            exigir(resumo.statusCode() == 200, "Resumo do periodo deve responder HTTP 200.");
            String r = resumo.body();
            exigir(r.contains("\"leituras\":5,"), "O resumo deve contar as 5 leituras semeadas.");
            exigir(r.contains("\"temperatura\":{\"minimo\":309.0,\"media\":313.4,\"maximo\":325.0}"),
                "Temperatura: minimo, media e maximo do periodo.");
            exigir(r.contains("\"ESTAVEL\":{\"leituras\":3,\"segundos\":9}")
                    && r.contains("\"ATENCAO\":{\"leituras\":1,\"segundos\":3}")
                    && r.contains("\"CRITICO\":{\"leituras\":1,\"segundos\":0}"),
                "Tempo por status: o intervalo vai para o status da leitura que o abre.");
            exigir(r.contains("\"totalOcorrencias\":2"),
                "Duas ocorrencias: a observacao do 3o ciclo e o alarme do ultimo.");
            exigir(r.contains("\"piorStatus\":\"ATENCAO\",\"sensores\":[\"1:TEMPERATURA\"],\"leituras\":1,\"emAndamento\":false")
                    && r.contains("\"piorStatus\":\"CRITICO\",\"sensores\":[\"2:PRESSAO\"],\"leituras\":1,\"emAndamento\":true"),
                "Cada ocorrencia traz pior status, sensores e se seguia aberta no fim do periodo.");
            exigir(r.contains("\"totalTurnos\":3")
                    && r.indexOf("\"nome\":\"\"") < r.indexOf("\"nome\":\"Ana Operadora\"")
                    && r.indexOf("\"nome\":\"Ana Operadora\"") < r.indexOf("\"nome\":\"Bruno Rocha\""),
                "Quem operou: linha do tempo sem operador -> Ana -> Bruno, com o trecho sem nome visivel.");
            exigir(r.contains("\"nome\":\"Ana Operadora\",\"origem\":\"DECLARADO_PELA_UI\",\"inicio\":\""
                    + T0.plusSeconds(3) + "\",\"fim\":\"" + T0.plusSeconds(6) + "\",\"leituras\":2"),
                "Cada turno traz inicio, fim e quantas leituras assinou.");
            exigir(get(cliente, base + "/resumo?operador=ana").body().contains("\"leituras\":2,"),
                "O resumo respeita os mesmos filtros da consulta.");
            exigir(get(cliente, base + "/resumo?de=ontem").statusCode() == 400,
                "Criterio invalido no resumo vira 400.");
            exigir(get(cliente, base + "/resumo?limite=1").body().contains("\"leituras\":5,"),
                "O resumo ignora o limite da tela: resumo de linhas cortadas sairia errado.");

            // 22. Lacuna: nucleo parado nao vira tempo em alarme e separa as ocorrencias.
            ResumoOperacional.Resumo comLacuna = ResumoOperacional.calcular(List.of(
                linha(T0, 310.0, 155.0, 2.4, 1100.0, 1, false, "Ana Operadora"),
                linha(T0.plusSeconds(3), 310.0, 155.0, 2.4, 1100.0, 1, false, "Ana Operadora"),
                linha(T0.plus(Duration.ofHours(8)), 310.0, 155.0, 2.4, 1100.0, 1, false, "Ana Operadora")));
            exigir(comLacuna.porStatus().get("CRITICO").segundos() == 3,
                "As 8 h com o nucleo parado nao contam como tempo em alarme.");
            exigir(comLacuna.totalOcorrencias() == 2,
                "A lacuna encerra a ocorrencia: o alarme depois dela e outra ocorrencia.");
            exigir(ResumoOperacional.calcular(List.of()).leituras() == 0,
                "Periodo sem leitura devolve resumo vazio, sem erro.");
            exigir(comLacuna.totalTurnos() == 2,
                "A lacuna tambem encerra o turno: mesma pessoa, 8 h depois, e outro turno.");

            // 23. Turno pela sessao da Central (#115): o nome vem da Central, nao do pedido.
            String sessao = turno + "/sessao";
            exigir(postCom(cliente, sessao, "JSESSIONID=valida", null).statusCode() == 503,
                "Sem validador configurado, a rota de sessao responde 503.");
            HttpServer central = centralFalsa();
            try {
                String origemTela = "http://localhost:5173";
                servidor.usarValidadorSessao(
                    ValidadorSessao.http("http://localhost:" + central.getAddress().getPort()), origemTela);

                exigir(postCom(cliente, sessao, null, origemTela).statusCode() == 401,
                    "Sem cookie de sessao, 401.");
                exigir(postCom(cliente, sessao, "JSESSIONID=forjada", origemTela).statusCode() == 401,
                    "Cookie que a Central nao reconhece, 401.");
                exigir(postCom(cliente, sessao, "JSESSIONID=guarda", origemTela).statusCode() == 403,
                    "Perfil fora da operacao (guarda) nao assume turno: 403.");
                exigir(!operadorDeServico.identificado(),
                    "Nenhuma tentativa recusada identifica operador.");

                HttpResponse<String> valida = postCom(cliente, sessao + "?operador=Nome%20Forjado", "JSESSIONID=valida", origemTela);
                exigir(valida.statusCode() == 200, "Sessao valida assume o turno: 200.");
                exigir(operadorDeServico.nome().equals("José Operador")
                        && operadorDeServico.origem() == OperadorDeServico.Origem.SESSAO_VALIDADA,
                    "O nome vem da Central (com acento), nao da query; origem SESSAO_VALIDADA.");
                exigir(origemTela.equals(valida.headers().firstValue("Access-Control-Allow-Origin").orElse(""))
                        && "true".equals(valida.headers().firstValue("Access-Control-Allow-Credentials").orElse("")),
                    "CORS com credenciais so para a origem da tela, nunca '*'.");
                exigir(postCom(cliente, sessao, "JSESSIONID=valida", "http://intruso.local")
                        .headers().firstValue("Access-Control-Allow-Origin").isEmpty(),
                    "Outra origem nao recebe permissao de CORS.");
            } finally {
                central.stop(0);
            }
            exigir(postCom(cliente, sessao, "JSESSIONID=valida", null).statusCode() == 503,
                "Central fora do ar: 503, e nao 401 (nao saber nao e sessao invalida).");
            post(cliente, turno + "/liberar");

            // 24. Sessao validada vence sem renovacao; declarada nao.
            RelogioDeTeste relogio = new RelogioDeTeste(T0);
            OperadorDeServico comValidade = new OperadorDeServico(relogio);
            comValidade.identificar("Ana Operadora", List.of("OPERADOR_REATOR"), OperadorDeServico.Origem.SESSAO_VALIDADA);
            relogio.avancar(Duration.ofSeconds(60));
            comValidade.identificar("Ana Operadora", List.of("OPERADOR_REATOR"), OperadorDeServico.Origem.SESSAO_VALIDADA);
            relogio.avancar(Duration.ofSeconds(60));
            exigir(comValidade.identificado() && comValidade.identificadoEm().equals(T0),
                "Renovar dentro da validade mantem o turno e o inicio original.");
            relogio.avancar(OperadorDeServico.VALIDADE_SESSAO);
            exigir(!comValidade.identificado() && comValidade.atual().nome().isEmpty(),
                "Sem renovacao por mais que a validade, o turno volta a nao identificado.");
            comValidade.identificar("Ana Operadora", List.of(), OperadorDeServico.Origem.DECLARADO_PELA_UI);
            relogio.avancar(Duration.ofHours(1));
            exigir(comValidade.identificado(), "Turno declarado (rota antiga) nao tem validade.");

            System.out.println("\n[SUCESSO] Consulta HTTP do historico + turno (RF16 fase 2) passou com 100% de exito!");
        } finally {
            servidor.parar();
        }
    }

    /** Cinco ciclos conhecidos, para os filtros terem resultado previsivel. */
    private static void semear(RegistroHistorico historico) {
        historico.registrar(linha(T0, 310.0, 155.0, 2.4, 1100.0, 0, false, ""));
        historico.registrar(linha(T0.plusSeconds(3), 312.0, 154.0, 2.5, 1095.0, 0, false, "Ana Operadora"));
        historico.registrar(linha(T0.plusSeconds(6), 311.0, 156.0, 2.4, 1090.0, 0, true, "Ana Operadora"));
        historico.registrar(linha(T0.plusSeconds(9), 309.0, 153.0, 2.3, 1105.0, 0, false, "Bruno Rocha"));
        historico.registrar(linha(T0.plusSeconds(12), 325.0, 161.0, 2.6, 1080.0, 1, false, "Bruno Rocha"));
    }

    private static SnapshotOperacional linha(
        Instant instante, double temp, double pressao, double radiacao, double fluxo,
        int alarmesAtivos, boolean observacao, String operador
    ) {
        boolean identificado = !operador.isEmpty();
        return new SnapshotOperacional(
            EventoDominio.REATOR_PRINCIPAL,
            instante, temp, pressao, radiacao, fluxo,
            alarmesAtivos > 0 ? List.of("2:PRESSAO") : List.of(),
            List.of(),
            observacao ? List.of("1:TEMPERATURA") : List.of(),
            List.of(),
            operador,
            identificado ? List.of("OPERADOR_REATOR") : List.of(),
            identificado
                ? OperadorDeServico.Origem.DECLARADO_PELA_UI
                : OperadorDeServico.Origem.NAO_IDENTIFICADO
        );
    }

    private static HttpResponse<String> get(HttpClient cliente, String url) throws Exception {
        return cliente.send(
            HttpRequest.newBuilder(URI.create(url)).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    }

    /** Conta linhas não vazias, ignorando o BOM que o Excel precisa. */
    private static int contarLinhas(String csv) {
        return (int) csv.replace("﻿", "").lines().filter(l -> !l.isBlank()).count();
    }

    private static HttpResponse<String> post(HttpClient cliente, String url) throws Exception {
        return cliente.send(
            HttpRequest.newBuilder(URI.create(url)).POST(HttpRequest.BodyPublishers.noBody()).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> postCom(HttpClient cliente, String url, String cookie, String origem)
        throws Exception {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create(url)).POST(HttpRequest.BodyPublishers.noBody());
        if (cookie != null) pedido.header("Cookie", cookie);
        if (origem != null) pedido.header("Origin", origem);
        return cliente.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Imita o {@code GET /api/auth/me} da Central: 200 para "valida" e "guarda", 401 no resto. */
    private static HttpServer centralFalsa() throws IOException {
        HttpServer central = HttpServer.create(new InetSocketAddress(obterPortaLivre()), 0);
        central.createContext("/api/auth/me", troca -> {
            String cookie = troca.getRequestHeaders().getFirst("Cookie");
            String corpo = null;
            if ("JSESSIONID=valida".equals(cookie)) {
                corpo = "{\"nome\":\"Jos\\u00e9 Operador\",\"email\":\"jose@usina.local\","
                    + "\"papeis\":[\"OPERADOR_REATOR\"],\"biometriaCadastrada\":false}";
            } else if ("JSESSIONID=guarda".equals(cookie)) {
                corpo = "{\"nome\":\"Guarda\",\"email\":\"guarda@usina.local\",\"papeis\":[\"GUARDA_ACESSO\"],"
                    + "\"biometriaCadastrada\":false}";
            }
            byte[] bytes = (corpo == null ? "" : corpo).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            troca.sendResponseHeaders(corpo == null ? 401 : 200, corpo == null ? -1 : bytes.length);
            if (corpo != null) {
                troca.getResponseBody().write(bytes);
            }
            troca.close();
        });
        central.start();
        return central;
    }

    private static final class RelogioDeTeste extends Clock {
        private Instant agora;

        RelogioDeTeste(Instant inicio) {
            this.agora = inicio;
        }

        void avancar(Duration quanto) {
            agora = agora.plus(quanto);
        }

        @Override
        public Instant instant() {
            return agora;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }
    }

    private static int obterPortaLivre() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void exigir(boolean condicao, String mensagem) {
        if (!condicao) {
            System.err.println("[FALHA] " + mensagem);
            throw new AssertionError(mensagem);
        }
        System.out.println("[OK] " + mensagem);
    }
}
