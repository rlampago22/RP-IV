package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.apiestado.http.RoteadorHttp;
import br.edu.unipampa.usina.auditorialogs.RegistroAuditoria;
import br.edu.unipampa.usina.controlereator.ReatorFacade;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;
import br.edu.unipampa.usina.historicooperacional.RegistroHistorico;
import br.edu.unipampa.usina.segurancaacesso.AcessoFacade;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Stub HTTP (JDK {@code com.sun.net.httpserver} — Zero External Dependencies) que expõe o
 * estado derivado do EventBus para o frontend React (T01–T05, Opção A).
 * Rotas e formato documentados em docs/api-estado-contrato.md.
 *
 * <p>Desde a #111 esta classe só monta a API: cria um handler por recurso, registra as rotas
 * deles no {@link RoteadorHttp} (Front Controller, que cuida de CORS, preflight e 404/405/500) e
 * liga o servidor. A regra de cada rota está no handler do recurso:
 * <ul>
 *   <li>{@link EstadoHandler} — {@code /api/estado}, {@code /api/tempo-real/*}</li>
 *   <li>{@link CenarioHandler} — {@code /api/cenarios/*}, {@code /api/demo/anomalia}</li>
 *   <li>{@link AlarmeHandler} — {@code /api/alarmes/{id}/reconhecer|resolver}</li>
 *   <li>{@link AuditoriaHandler} — {@code /api/auditoria/integridade}</li>
 *   <li>{@link AcessoHandler} — {@code /api/acesso/solicitar|registros}</li>
 *   <li>{@link HistoricoHandler} — {@code /api/historico}, {@code /dias}, {@code /resumo}, {@code /exportar}</li>
 *   <li>{@link TurnoHandler} — {@code /api/turno}, {@code /api/turno/liberar}, {@code /api/turno/sessao}</li>
 * </ul>
 */
public final class ApiEstadoHttpServer {
    private final int porta;
    private final CenarioHandler cenarios;
    private final TurnoHandler turno;
    private final RoteadorHttp roteador;
    private HttpServer server;
    /** Origem da tela autorizada a mandar o cookie de sessão (CORS com credenciais não aceita "*"). */
    private volatile String origemTela = System.getProperty("usina.ui.origem",
        System.getenv().getOrDefault("USINA_UI_ORIGEM", "http://localhost:5173"));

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
        this.porta = porta;
        BloqueioContingencia bloqueio = new BloqueioContingencia(estado);
        this.cenarios = new CenarioHandler(estado, reator, bloqueio);
        this.turno = new TurnoHandler(operadorDeServico);
        this.roteador = new RoteadorHttp()
            .permitirCredenciais(origemTela)
            .registrar(new EstadoHandler(estado, bloqueio))
            .registrar(cenarios)
            .registrar(new AlarmeHandler(estado, alarmes, reator))
            .registrar(new AuditoriaHandler(auditoria))
            .registrar(new AcessoHandler(acesso))
            .registrar(new HistoricoHandler(historico))
            .registrar(turno);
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
        cenarios.registrarReatores(reatores, segurarSimulacao);
    }

    /** Issue #96: o cadastro mudou com o núcleo no ar — cenário em reator desativado passa a dar 404. */
    public void atualizarReatores(Map<String, ReatorFacade> reatores) {
        cenarios.atualizarReatores(reatores);
    }

    /**
     * Issue #115 — liga a validação de sessão do turno (ver {@link ValidadorSessao}): a partir
     * daqui {@code /api/turno/sessao} confirma o dono do cookie na Central em vez de responder 503.
     * {@code origemTela}, se não nula/branca, substitui a origem autorizada no CORS com credenciais.
     */
    public void usarValidadorSessao(ValidadorSessao validador, String origemTela) {
        turno.usarValidadorSessao(validador);
        if (origemTela != null && !origemTela.isBlank()) {
            this.origemTela = origemTela;
        }
        roteador.permitirCredenciais(this.origemTela);
    }

    public void iniciar() throws IOException {
        server = HttpServer.create(new InetSocketAddress(porta), 0);
        server.createContext("/api/", roteador);
        server.setExecutor(null);
        server.start();
        System.out.println("[API ESTADO] Ouvindo em http://localhost:" + porta + "/api/estado");
    }

    public void parar() {
        if (server != null) {
            server.stop(0);
        }
    }
}
