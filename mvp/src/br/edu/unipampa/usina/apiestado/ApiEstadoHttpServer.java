package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.auditorialogs.RegistroAuditoria;
import br.edu.unipampa.usina.controlereator.ReatorFacade;
import br.edu.unipampa.usina.segurancaacesso.AcessoFacade;
import br.edu.unipampa.usina.segurancaacesso.RegistroAcesso;
import br.edu.unipampa.usina.historicooperacional.FiltroHistorico;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;
import br.edu.unipampa.usina.historicooperacional.RegistroHistorico;
import br.edu.unipampa.usina.historicooperacional.ResumoOperacional;
import br.edu.unipampa.usina.historicooperacional.ResultadoConsulta;
import br.edu.unipampa.usina.historicooperacional.SnapshotOperacional;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stub HTTP (JDK {@code com.sun.net.httpserver} — Zero External Dependencies) que expõe o
 * estado derivado do EventBus para o frontend React (T01–T05, Opção A).
 * Rotas e formato documentados em docs/api-estado-contrato.md.
 */
public final class ApiEstadoHttpServer {
    private static final Pattern ALARME_RECONHECER = Pattern.compile("^/api/alarmes/([^/]+)/reconhecer$");
    private static final Pattern ALARME_RESOLVER = Pattern.compile("^/api/alarmes/([^/]+)/resolver$");
    private static final Pattern CENARIO_PATTERN = Pattern.compile("^/api/cenarios/([^/]+)$");

    /** Fuso do relatório de operação: o dia do histórico é o dia local, não o dia UTC. */
    private static final ZoneId FUSO_OPERACAO = ZoneId.of("America/Sao_Paulo");

    private final EstadoAgregador estado;
    private final AlarmeFacade alarmes;
    private final ReatorFacade reator;
    private final AcessoFacade acesso;
    private final RegistroHistorico historico;
    private final OperadorDeServico operadorDeServico;
    private final RegistroAuditoria auditoria;
    private final int porta;
    /** Trocado inteiro pelo sincronizador do cadastro (#96) enquanto as threads HTTP leem. */
    private volatile Map<String, ReatorFacade> reatoresPorId;
    private volatile Consumer<String> segurarSimulacao = reatorId -> { };
    private HttpServer server;
    /** Issue #115 — confirma a sessão da Central; nulo deixa {@code /api/turno/sessao} em 503. */
    private volatile ValidadorSessao validadorSessao;
    /** Origem da tela autorizada a mandar o cookie de sessão (CORS com credenciais não aceita "*"). */
    private volatile String origemTela = System.getProperty("usina.ui.origem",
        System.getenv().getOrDefault("USINA_UI_ORIGEM", "http://localhost:5173"));
    private static final Set<String> PAPEIS_DA_CENTRAL =
        Set.of("OPERADOR_REATOR", "SUPERVISAO_CENTRAL", "ADMINISTRADOR_SISTEMA");

    public ApiEstadoHttpServer(
        EstadoAgregador estado,
        AlarmeFacade alarmes,
        ReatorFacade reator,
        AcessoFacade acesso,
        RegistroHistorico historico,
        OperadorDeServico operadorDeServico,
        int porta
    ) {
        this(estado, alarmes, reator, acesso, historico, operadorDeServico, null, porta);
    }

    /** {@code auditoria} pode ser nula; nesse caso {@code /api/auditoria/integridade} responde 503. */
    public ApiEstadoHttpServer(
        EstadoAgregador estado,
        AlarmeFacade alarmes,
        ReatorFacade reator,
        AcessoFacade acesso,
        RegistroHistorico historico,
        OperadorDeServico operadorDeServico,
        RegistroAuditoria auditoria,
        int porta
    ) {
        this.estado = estado;
        this.alarmes = alarmes;
        this.reator = reator;
        this.acesso = acesso;
        this.auditoria = auditoria;
        this.historico = historico;
        this.operadorDeServico = operadorDeServico;
        this.porta = porta;
        this.reatoresPorId = Map.of(reator.getReatorId(), reator);
    }

    /**
     * Habilita {@code ?reator=R-0X} nas rotas de cenário (aba Demo e Sensores com reator escolhido).
     *
     * @param reatores         facades dos reatores da usina, por id
     * @param segurarSimulacao chamado antes de aplicar o cenário num reator específico: segura a
     *                         simulação <b>daquele</b> reator por alguns segundos, para o resultado do
     *                         cenário ficar visível sem pausar os outros
     */
    public void registrarReatores(Map<String, ReatorFacade> reatores, Consumer<String> segurarSimulacao) {
        this.reatoresPorId = Map.copyOf(reatores);
        this.segurarSimulacao = segurarSimulacao == null ? reatorId -> { } : segurarSimulacao;
    }

    /** Issue #96: o cadastro mudou com o núcleo no ar — cenário em reator retirado passa a dar 404. */
    /** Issue #115 — liga a validação de sessão do turno (ver {@link ValidadorSessao}). */
    public void usarValidadorSessao(ValidadorSessao validador, String origemTela) {
        this.validadorSessao = validador;
        if (origemTela != null && !origemTela.isBlank()) {
            this.origemTela = origemTela;
        }
    }

    public void atualizarReatores(Map<String, ReatorFacade> reatores) {
        this.reatoresPorId = Map.copyOf(reatores);
    }

    public void iniciar() throws IOException {
        server = HttpServer.create(new InetSocketAddress(porta), 0);
        server.createContext("/api/estado", this::tratarEstado);
        server.createContext("/api/tempo-real/iniciar", exchange -> tratarTempoReal(exchange, true));
        server.createContext("/api/tempo-real/pausar", exchange -> tratarTempoReal(exchange, false));
        server.createContext("/api/cenarios/", this::tratarCenario);
        server.createContext("/api/demo/anomalia", this::tratarAnomaliaDemo);
        server.createContext("/api/alarmes/", this::tratarAcaoAlarme);
        server.createContext("/api/auditoria/integridade", this::tratarIntegridadeAuditoria);
        server.createContext("/api/acesso/", this::tratarAcesso);
        server.createContext("/api/historico", this::tratarHistorico);
        server.createContext("/api/historico/dias", this::tratarHistoricoDias);
        server.createContext("/api/historico/exportar", this::tratarExportarHistorico);
        server.createContext("/api/historico/resumo", this::tratarResumoHistorico);
        server.createContext("/api/turno", this::tratarTurno);
        server.createContext("/api/turno/liberar", this::tratarLiberarTurno);
        server.createContext("/api/turno/sessao", this::tratarTurnoSessao);
        server.setExecutor(null);
        server.start();
        System.out.println("[API ESTADO] Ouvindo em http://localhost:" + porta + "/api/estado");
    }

    public void parar() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void tratarEstado(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "GET")) {
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        responder(exchange, 200, EstadoJson.escrever(estado.snapshot()));
    }

    private void tratarTempoReal(HttpExchange exchange, boolean ativo) throws IOException {
        if (comCorsEPreflight(exchange, "POST")) {
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        if (!estado.definirTempoReal(ativo)) {
            responderBloqueioContingencia(exchange);
            return;
        }
        responder(exchange, 200, EstadoJson.escrever(estado.snapshot()));
    }

    /**
     * T05 (#52) + seeds T02 (#50): {@code POST /api/cenarios/{normal|observacao|falha|critico}}.
     * Normal/Observação usam {@link CenariosMedicao} (histórico previsível).
     *
     * <p>Sem {@code ?reator=}: comportamento original — reator principal, tempo real pausado.
     * Com {@code ?reator=R-0X}: aplica naquele reator e segura só a simulação dele; os outros
     * reatores continuam atualizando (demonstração do painel de 5 reatores).
     */
    private void tratarCenario(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "POST")) {
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }

        if (estado.isContingenciaAtiva()) {
            responderBloqueioContingencia(exchange);
            return;
        }

        String caminho = exchange.getRequestURI().getPath();
        Matcher matcher = CENARIO_PATTERN.matcher(caminho);
        if (!matcher.matches()) {
            responder(exchange, 404, "{\"erro\":\"rota de cenario nao encontrada\"}");
            return;
        }

        String cenario = matcher.group(1).toLowerCase();
        if (!List.of("normal", "observacao", "falha", "critico").contains(cenario)) {
            responder(exchange, 400, "{\"erro\":\"cenario desconhecido: " + cenario + "\"}");
            return;
        }
        ReatorFacade alvo = alvoDoCenario(exchange);
        if (alvo == null) {
            return;
        }
        switch (cenario) {
            case "normal" -> CenariosMedicao.aplicarNormal(alvo);
            case "observacao" -> CenariosMedicao.aplicarObservacao(alvo);
            case "falha" -> alvo.simularFalhaSensor(
                2L,
                "Falha de comunicacao de telemetria no barramento"
            );
            default -> aplicarAnomaliaCritica(alvo);
        }
        responder(exchange, 200, EstadoJson.escrever(estado.snapshot()));
    }

    /** Alias do roteiro José (#66): mesmo efeito de {@code POST /api/cenarios/critico}. */
    private void tratarAnomaliaDemo(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "POST")) {
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        if (estado.isContingenciaAtiva()) {
            responderBloqueioContingencia(exchange);
            return;
        }
        ReatorFacade alvo = alvoDoCenario(exchange);
        if (alvo == null) {
            return;
        }
        aplicarAnomaliaCritica(alvo);
        responder(exchange, 200, EstadoJson.escrever(estado.snapshot()));
    }

    /**
     * Resolve o reator do cenário e prepara a simulação. Responde 404 e devolve {@code null} se o
     * reator pedido não existe.
     */
    private ReatorFacade alvoDoCenario(HttpExchange exchange) throws IOException {
        String reatorId = parametrosDaQuery(exchange.getRequestURI().getRawQuery()).get("reator");
        if (reatorId == null || reatorId.isBlank()) {
            estado.definirTempoReal(false);
            return reator;
        }
        ReatorFacade alvo = reatoresPorId.get(reatorId);
        if (alvo == null) {
            responder(exchange, 404, "{\"erro\":\"reator desconhecido: " + reatorId.replace("\"", "") + "\"}");
            return null;
        }
        segurarSimulacao.accept(reatorId);
        return alvo;
    }

    /** Temp crítica; fluxo baixo só se o sensor 4 estiver cadastrado (demo completa). */
    private static void aplicarAnomaliaCritica(ReatorFacade alvo) {
        alvo.receberLeitura(1L, 372.0);
        if (alvo.obterSensor(4L) != null) {
            alvo.receberLeitura(4L, 420.0);
        }
    }

    private void tratarAcaoAlarme(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "POST")) {
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }

        String corpo = lerCorpo(exchange);
        String caminho = exchange.getRequestURI().getPath();
        Matcher reconhecer = ALARME_RECONHECER.matcher(caminho);
        if (reconhecer.matches()) {
            String operador = lerCampoJson(corpo, "operador", "Operador de Reator (UI Web)");
            String justificativa = lerCampoJson(corpo, "justificativa", "Reconhecido via T01 Overview");
            boolean ok = alarmes.reconhecerAlarme(reconhecer.group(1), operador, justificativa);
            responder(exchange, ok ? 200 : statusFalhaAcaoAlarme(reconhecer.group(1)),
                EstadoJson.escrever(estado.snapshot()));
            return;
        }

        Matcher resolver = ALARME_RESOLVER.matcher(caminho);
        if (resolver.matches()) {
            String responsavel = lerCampoJson(corpo, "operador", "Engenheiro de Turno (UI Web)");
            if ("Engenheiro de Turno (UI Web)".equals(responsavel)) {
                responsavel = lerCampoJson(corpo, "responsavel", responsavel);
            }
            String solucao = lerCampoJson(corpo, "solucao", "Parametros normalizados via T01 Overview");
            String alarmeId = resolver.group(1);
            Long sensorDoAlarme = alarmes.consultarAlarmes().stream()
                .filter(a -> a.getId().equalsIgnoreCase(alarmeId))
                .map(a -> a.getOrigem().sensorId())
                .findFirst()
                .orElse(null);
            boolean ok = alarmes.resolverAlarme(alarmeId, responsavel, solucao);
            if (ok && sensorDoAlarme != null) {
                CenariosMedicao.normalizarSensor(reator, sensorDoAlarme);
            }
            responder(exchange, ok ? 200 : statusFalhaAcaoAlarme(alarmeId),
                EstadoJson.escrever(estado.snapshot()));
            return;
        }

        responder(exchange, 404, "{\"erro\":\"rota nao encontrada\"}");
    }

    private int statusFalhaAcaoAlarme(String alarmeId) {
        boolean existe = alarmes.consultarAlarmes().stream()
            .anyMatch(alarme -> alarme.getId().equalsIgnoreCase(alarmeId));
        return existe ? 409 : 404;
    }

    /**
     * T04: {@code GET /api/auditoria/integridade} recalcula a cadeia SHA-256 gravada na
     * tabela {@code nucleo.auditoria_evento} do banco e informa se está íntegra.
     */
    private void tratarIntegridadeAuditoria(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "GET")) {
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        if (auditoria == null) {
            responder(exchange, 503, "{\"erro\":\"auditoria nao configurada\"}");
            return;
        }
        boolean integra = auditoria.verificarIntegridade();
        var entradas = auditoria.consultar();
        String ultimoHash = entradas.isEmpty() ? "" : entradas.get(entradas.size() - 1).hashCurto();
        responder(
            exchange,
            200,
            "{\"integra\":" + integra
                + ",\"entradas\":" + entradas.size()
                + ",\"ultimoHash\":\"" + ultimoHash + "\"}"
        );
    }

    private void tratarAcesso(HttpExchange exchange) throws IOException {
        String caminho = exchange.getRequestURI().getPath();
        if (caminho.endsWith("/solicitar")) {
            if (comCorsEPreflight(exchange, "POST")) {
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
                return;
            }
            if (acesso == null) {
                responder(exchange, 503, "{\"erro\":\"modulo de acesso indisponivel\"}");
                return;
            }
            String corpo = lerCorpo(exchange);
            String credencial = lerCampoJson(corpo, "credencial", "");
            String area = lerCampoJson(corpo, "area", "");
            RegistroAcesso registro = acesso.solicitarAcesso(credencial, area);
            responder(exchange, 200, escreverRegistro(registro));
            return;
        }
        if (caminho.endsWith("/registros")) {
            if (comCorsEPreflight(exchange, "GET")) {
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
                return;
            }
            if (acesso == null) {
                responder(exchange, 503, "{\"erro\":\"modulo de acesso indisponivel\"}");
                return;
            }
            responder(exchange, 200, escreverLista(acesso.listarRegistros()));
            return;
        }
        if (comCorsEPreflight(exchange, "GET")) {
            return;
        }
        responder(exchange, 404, "{\"erro\":\"rota de acesso nao encontrada\"}");
    }

    private static String escreverRegistro(RegistroAcesso registro) {
        return "{"
            + "\"id\":\"" + escapar(registro.getId()) + "\","
            + "\"credencial\":\"" + escapar(registro.getCredencial()) + "\","
            + "\"area\":\"" + escapar(registro.getArea()) + "\","
            + "\"resultado\":\"" + escapar(registro.getResultado()) + "\","
            + "\"ocorridoEm\":\"" + registro.getOcorridoEm() + "\""
            + "}";
    }

    private static String escreverLista(List<RegistroAcesso> registros) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < registros.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escreverRegistro(registros.get(i)));
        }
        return sb.append(']').toString();
    }

    private static String lerCorpo(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static String lerCampoJson(String json, String campo, String padrao) {
        if (json == null || json.isBlank()) {
            return padrao;
        }
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(campo) + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher matcher = pattern.matcher(json);
        if (matcher.find()) {
            String valor = matcher.group(1).trim();
            return valor.isEmpty() ? padrao : valor;
        }
        return padrao;
    }

    private static String escapar(String valor) {
        return valor == null ? "" : valor.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * RF16 — consulta filtrada do histórico operacional. Critérios na query string.
     */
    private void tratarHistorico(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "GET")) {
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        Map<String, String> parametros = parametrosDaQuery(exchange.getRequestURI().getRawQuery());
        try {
            FiltroHistorico filtro = filtroDe(parametros);
            int limite = inteiro(parametros.get("limite"), RegistroHistorico.LIMITE_PADRAO);
            ResultadoConsulta resultado = historico.consultar(filtro, limite);
            responder(exchange, 200, HistoricoJson.escrever(resultado, filtro));
        } catch (FiltroHistorico.FiltroInvalidoException invalido) {
            responder(exchange, 400, "{\"erro\":" + jsonTexto(invalido.getMessage()) + "}");
        }
    }

    /**
     * RF16 — saídas de operação: um resumo por (dia local + operador), para o primeiro nível do
     * T06. O dia é calculado em {@link #FUSO_OPERACAO}, não em UTC.
     */
    private void tratarHistoricoDias(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "GET")) {
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        try {
            FiltroHistorico filtro = filtroDe(parametrosDaQuery(exchange.getRequestURI().getRawQuery()));
            responder(exchange, 200, HistoricoJson.escreverDias(
                historico.agruparPorDia(filtro, FUSO_OPERACAO), filtro, FUSO_OPERACAO));
        } catch (FiltroHistorico.FiltroInvalidoException invalido) {
            responder(exchange, 400, "{\"erro\":" + jsonTexto(invalido.getMessage()) + "}");
        }
    }

    /**
     * Issue #115 — resumo operacional do período para o "Relatório do dia": calculado sobre o
     * conjunto completo (sem o limite da tela), mesmos filtros da consulta.
     */
    private void tratarResumoHistorico(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "GET")) {
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        try {
            FiltroHistorico filtro = filtroDe(parametrosDaQuery(exchange.getRequestURI().getRawQuery()));
            responder(exchange, 200, HistoricoJson.escreverResumo(
                ResumoOperacional.calcular(historico.exportar(filtro)), filtro));
        } catch (FiltroHistorico.FiltroInvalidoException invalido) {
            responder(exchange, 400, "{\"erro\":" + jsonTexto(invalido.getMessage()) + "}");
        }
    }

    /** RF17 — baixa o recorte filtrado como CSV, no mesmo formato do arquivo persistido. */
    private void tratarExportarHistorico(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "GET")) {
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        Map<String, String> parametros = parametrosDaQuery(exchange.getRequestURI().getRawQuery());
        try {
            FiltroHistorico filtro = filtroDe(parametros);
            StringBuilder csv = new StringBuilder(SnapshotOperacional.CABECALHO).append('\n');
            for (SnapshotOperacional registro : historico.exportar(filtro)) {
                csv.append(registro.linhaCsv()).append('\n');
            }
            responderCsv(exchange, nomeDoArquivo(), csv.toString());
        } catch (FiltroHistorico.FiltroInvalidoException invalido) {
            responder(exchange, 400, "{\"erro\":" + jsonTexto(invalido.getMessage()) + "}");
        }
    }

    private static String nomeDoArquivo() {
        return "historico-operacional-"
            + Instant.now().toString().replace(':', '-').replace('.', '-')
            + ".csv";
    }

    /**
     * Declara quem está de serviço, para o histórico registrar o operador junto das medições.
     *
     * <p>A origem é <b>sempre</b> {@code DECLARADO_PELA_UI}: esta rota não valida sessão nenhuma
     * (a autenticação roda em outro processo), então ela não pode ter o poder de afirmar
     * {@code SESSAO_VALIDADA} — senão um {@code curl} se passaria por identidade verificada.
     */
    private void tratarTurno(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "POST")) {
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        Map<String, String> parametros = parametrosDaQuery(exchange.getRequestURI().getRawQuery());
        String nome = parametros.get("operador");
        if (nome == null || nome.isBlank()) {
            responder(exchange, 400, "{\"erro\":\"informe o parametro operador\"}");
            return;
        }
        operadorDeServico.identificar(
            nome,
            papeisDeParametro(parametros.get("papeis")),
            OperadorDeServico.Origem.DECLARADO_PELA_UI
        );
        responder(exchange, 200, turnoJson());
    }

    /**
     * Issue #115 — turno pela sessão da Central: o nome vem de {@code /api/auth/me}, não do
     * pedido. A tela chama ao entrar e a cada 30 s (renovação; ver
     * {@link OperadorDeServico#VALIDADE_SESSAO}). 401 sem sessão válida, 403 para perfil fora da
     * operação, 503 se a Central não responder.
     */
    private void tratarTurnoSessao(HttpExchange exchange) throws IOException {
        if (comCorsComCredenciais(exchange, "POST")) {
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        ValidadorSessao validador = validadorSessao;
        if (validador == null) {
            responder(exchange, 503, "{\"erro\":\"validacao de sessao nao configurada\"}");
            return;
        }
        Optional<ValidadorSessao.Sessao> sessao;
        try {
            sessao = validador.validar(exchange.getRequestHeaders().getFirst("Cookie"));
        } catch (IOException centralFora) {
            responder(exchange, 503, "{\"erro\":" + jsonTexto("Central indisponivel: " + centralFora.getMessage()) + "}");
            return;
        }
        if (sessao.isEmpty()) {
            responder(exchange, 401, "{\"erro\":\"sessao da Central ausente ou expirada\"}");
            return;
        }
        ValidadorSessao.Sessao dono = sessao.get();
        if (dono.papeis().stream().noneMatch(PAPEIS_DA_CENTRAL::contains)) {
            responder(exchange, 403, "{\"erro\":\"perfil sem turno na operacao\"}");
            return;
        }
        operadorDeServico.identificar(dono.nome(), dono.papeis(), OperadorDeServico.Origem.SESSAO_VALIDADA);
        responder(exchange, 200, turnoJson());
    }

    private void tratarLiberarTurno(HttpExchange exchange) throws IOException {
        if (comCorsEPreflight(exchange, "POST")) {
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            responder(exchange, 405, "{\"erro\":\"metodo nao suportado\"}");
            return;
        }
        operadorDeServico.liberar();
        responder(exchange, 200, turnoJson());
    }

    private String turnoJson() {
        StringBuilder papeis = new StringBuilder("[");
        List<String> lista = operadorDeServico.papeis();
        for (int i = 0; i < lista.size(); i++) {
            if (i > 0) {
                papeis.append(',');
            }
            papeis.append(jsonTexto(lista.get(i)));
        }
        papeis.append(']');
        Instant desde = operadorDeServico.identificadoEm();
        return "{\"operador\":" + jsonTexto(operadorDeServico.nome())
            + ",\"papeis\":" + papeis
            + ",\"origem\":" + jsonTexto(operadorDeServico.origem().name())
            + ",\"identificadoEm\":" + (desde == null ? "null" : jsonTexto(desde.toString()))
            + "}";
    }

    private static List<String> papeisDeParametro(String valor) {
        if (valor == null || valor.isBlank()) {
            return List.of();
        }
        return List.of(valor.split("[|,]"));
    }

    private static FiltroHistorico filtroDe(Map<String, String> p) {
        return new FiltroHistorico(
            instante(p.get("de"), "de"),
            instante(p.get("ate"), "ate"),
            new FiltroHistorico.Faixa(decimal(p.get("temperaturaMin"), "temperaturaMin"),
                decimal(p.get("temperaturaMax"), "temperaturaMax")),
            new FiltroHistorico.Faixa(decimal(p.get("pressaoMin"), "pressaoMin"),
                decimal(p.get("pressaoMax"), "pressaoMax")),
            new FiltroHistorico.Faixa(decimal(p.get("radiacaoMin"), "radiacaoMin"),
                decimal(p.get("radiacaoMax"), "radiacaoMax")),
            new FiltroHistorico.Faixa(decimal(p.get("fluxoMin"), "fluxoMin"),
                decimal(p.get("fluxoMax"), "fluxoMax")),
            p.get("operador"),
            p.get("reator")
        );
    }

    private static Map<String, String> parametrosDaQuery(String query) {
        Map<String, String> parametros = new HashMap<>();
        if (query == null || query.isBlank()) {
            return parametros;
        }
        for (String par : query.split("&")) {
            int igual = par.indexOf('=');
            if (igual <= 0) {
                continue;
            }
            String chave = URLDecoder.decode(par.substring(0, igual), StandardCharsets.UTF_8);
            String valor = URLDecoder.decode(par.substring(igual + 1), StandardCharsets.UTF_8);
            if (!valor.isBlank()) {
                parametros.put(chave, valor);
            }
        }
        return parametros;
    }

    private static Instant instante(String valor, String campo) {
        if (valor == null) {
            return null;
        }
        try {
            return Instant.parse(valor);
        } catch (RuntimeException invalido) {
            throw new FiltroHistorico.FiltroInvalidoException(
                "Parametro " + campo + " deve ser data ISO-8601 (ex.: 2026-10-05T12:00:00Z).");
        }
    }

    private static Double decimal(String valor, String campo) {
        if (valor == null) {
            return null;
        }
        try {
            return Double.parseDouble(valor);
        } catch (NumberFormatException invalido) {
            throw new FiltroHistorico.FiltroInvalidoException("Parametro " + campo + " deve ser numerico.");
        }
    }

    private static int inteiro(String valor, int padrao) {
        if (valor == null) {
            return padrao;
        }
        try {
            return Integer.parseInt(valor);
        } catch (NumberFormatException invalido) {
            throw new FiltroHistorico.FiltroInvalidoException("Parametro limite deve ser inteiro.");
        }
    }

    private static String jsonTexto(String valor) {
        return "\"" + (valor == null ? "" : valor.replace("\\", "\\\\").replace("\"", "\\\"")) + "\"";
    }

    /**
     * RF10 / #99: com protocolo de contingência ativo as operações de rotina (cenários, anomalia de
     * demonstração, ligar o tempo real) ficam travadas — 423 Locked, dizendo qual protocolo trava.
     * Consultas (GET) e o tratamento de alarmes continuam liberados.
     */
    private void responderBloqueioContingencia(HttpExchange exchange) throws IOException {
        String motivo = estado.contingenciasAtivas().stream()
            .map(c -> c.nome() + " (emergencia #" + c.emergenciaId() + ", ativado por " + c.ativadoPor() + ")")
            .reduce((a, b) -> a + "; " + b)
            .orElse("protocolo de contingencia");
        responder(exchange, 423, "{\"erro\":\"protocolo de contingencia ativo\",\"bloqueadoPor\":"
            + jsonTexto(motivo) + "}");
    }

    /**
     * CORS para rota que recebe o cookie de sessão: com credenciais o navegador exige a origem
     * exata (não "*"), então só a tela configurada é autorizada.
     */
    private boolean comCorsComCredenciais(HttpExchange exchange, String metodoPermitido) throws IOException {
        String origem = exchange.getRequestHeaders().getFirst("Origin");
        if (origem != null && origem.equals(origemTela)) {
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", origem);
            exchange.getResponseHeaders().add("Access-Control-Allow-Credentials", "true");
            exchange.getResponseHeaders().add("Access-Control-Allow-Methods", metodoPermitido + ", OPTIONS");
            exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");
        }
        exchange.getResponseHeaders().add("Vary", "Origin");
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    private boolean comCorsEPreflight(HttpExchange exchange, String metodoPermitido) throws IOException {
        exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().add("Access-Control-Allow-Methods", metodoPermitido + ", OPTIONS");
        exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    /**
     * Devolve um arquivo para download. O BOM UTF-8 faz o Excel reconhecer a codificação — sem
     * ele, nomes de operador acentuados (ex.: "Supervisão Central") saem corrompidos na planilha.
     */
    private void responderCsv(HttpExchange exchange, String nomeArquivo, String csv) throws IOException {
        byte[] corpo = csv.getBytes(StandardCharsets.UTF_8);
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        exchange.getResponseHeaders().add("Content-Type", "text/csv; charset=utf-8");
        exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"" + nomeArquivo + "\"");
        exchange.sendResponseHeaders(200, bom.length + corpo.length);
        try (OutputStream saida = exchange.getResponseBody()) {
            saida.write(bom);
            saida.write(corpo);
        }
    }

    private void responder(HttpExchange exchange, int status, String corpoJson) throws IOException {
        byte[] bytes = corpoJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream saida = exchange.getResponseBody()) {
            saida.write(bytes);
        }
    }
}
