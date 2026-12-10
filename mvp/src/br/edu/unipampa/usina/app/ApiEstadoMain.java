package br.edu.unipampa.usina.app;

import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.alarmes.AlarmeFactory;
import br.edu.unipampa.usina.alarmes.AvaliadorFaixaSegura;
import br.edu.unipampa.usina.alarmes.RegistroAlarme;
import br.edu.unipampa.usina.apiestado.ApiEstadoHttpServer;
import br.edu.unipampa.usina.apiestado.ValidadorSessao;
import br.edu.unipampa.usina.apiestado.EncaminhadorEventosSpring;
import br.edu.unipampa.usina.apiestado.EstadoAgregador;
import br.edu.unipampa.usina.auditorialogs.AuditoriaSubscriber;
import br.edu.unipampa.usina.auditorialogs.RegistroAuditoria;
import br.edu.unipampa.usina.contingencia.FonteHttpContingencia;
import br.edu.unipampa.usina.contingencia.OuvinteContingenciaBanco;
import br.edu.unipampa.usina.contingencia.SincronizadorContingencia;
import br.edu.unipampa.usina.controlereator.CadastroReatores;
import br.edu.unipampa.usina.controlereator.ReatorFacade;
import br.edu.unipampa.usina.segurancaacesso.AcessoFacade;
import br.edu.unipampa.usina.segurancaacesso.RegistroAcessoRepositorio;
import br.edu.unipampa.usina.historicooperacional.HistoricoSubscriber;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;
import br.edu.unipampa.usina.historicooperacional.RegistroHistorico;
import br.edu.unipampa.usina.infraestruturaeventos.EventBus;
import br.edu.unipampa.usina.persistencia.ConexaoBanco;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sobe o backend EDA (EventBus + facades) e expõe {@code /api/estado} para o frontend React
 * (T01 Overview, Opção A). Contrato: docs/api-estado-contrato.md.
 */
public final class ApiEstadoMain {
    /** Padrão 8080; {@code -Dusina.api.porta=...} sobe outra instância sem disputar a porta. */
    private static final int PORTA = Integer.getInteger("usina.api.porta", 8080);
    /** De quanto em quanto tempo o núcleo relê o cadastro de reatores (#96). */
    private static final Duration INTERVALO_CADASTRO = Duration.ofSeconds(2);

    private ApiEstadoMain() {}

    public static void main(String[] args) throws IOException {
        EventBus eventBus = new EventBus();
        RegistroAuditoria registro = RegistroAuditoria.abrirPadrao();
        new AuditoriaSubscriber(eventBus, registro);

        // Antes do HistoricoSubscriber de propósito (#108): o EventBus chama os assinantes globais
        // na ordem de inscrição. No Postgres, gravar a linha do histórico dispara o trigger de push
        // e o Spring busca o snapshot na hora — ele já precisa trazer o alarme que gerou a linha.
        EstadoAgregador estado = new EstadoAgregador(eventBus);

        RegistroHistorico historico = RegistroHistorico.abrirPadrao();
        OperadorDeServico operadorDeServico = new OperadorDeServico();
        new HistoricoSubscriber(eventBus, historico, operadorDeServico);

        // RF05/RF08/RNF09 (#122): alarme e registro de acesso persistem em nucleo.alarme/nucleo.registro_acesso
        // e recarregam o pendente/histórico ao reiniciar, em vez de só viverem na lista em memória.
        AlarmeFacade alarmeFacade = new AlarmeFacade(
            eventBus, new AvaliadorFaixaSegura(), new AlarmeFactory(), RegistroAlarme.abrirPadrao());
        AcessoFacade acesso = new AcessoFacade(eventBus, RegistroAcessoRepositorio.abrirPadrao());

        // Origem do push de dado crítico (#96/#108):
        // - Postgres: o trigger do banco (CREATE TRIGGER + pg_notify, V9 do backend) avisa o Spring;
        //   o núcleo não encaminha nada, senão o mesmo alarme chegaria duas vezes.
        // - H2 (padrão, testes): não há trigger; o EncaminhadorEventosSpring encaminha o evento do
        //   barramento. Inscrito depois do EstadoAgregador para o snapshot já incluir o evento.
        if (ConexaoBanco.padrao().isPostgres()) {
            System.out.println("[PUSH] Banco Postgres: o push critico sai do trigger do banco (pg_notify), nao do nucleo.");
        } else {
            new EncaminhadorEventosSpring(eventBus, estado);
        }

        // #96: quais reatores existem, os sensores de cada um, as faixas e os setpoints vêm do
        // cadastro no banco (nucleo.reator / nucleo.sensor_reator), não mais do código.
        // A conexão fica aberta: o sincronizador relê o cadastro durante toda a execução.
        CadastroReatores cadastro = CadastroReatores.abrirPadrao();
        List<CadastroReatores.ReatorCadastrado> cadastrados = cadastro.listarAtivos();
        if (cadastrados.isEmpty()) {
            throw new IllegalStateException("Nenhum reator ativo em " + CadastroReatores.TABELA_REATOR + ".");
        }

        // Cada reator tem a sua facade (e o seu repositório de medições), todas no mesmo
        // barramento — alarmes, auditoria e o painel observam todos sem saber quantos são.
        List<ReatorFacade> reatores = new ArrayList<>();
        Map<String, Map<Long, Double>> setpoints = new LinkedHashMap<>();
        for (CadastroReatores.ReatorCadastrado cadastrado : cadastrados) {
            ReatorFacade reator = new ReatorFacade(eventBus, cadastrado.id());
            cadastrado.sensores().forEach(reator::registrarSensor);
            reatores.add(reator);
            setpoints.put(cadastrado.id(), cadastrado.setpoints());
        }
        // O primeiro na ordem do cadastro é o principal: cenários do T05, T01, T02 e histórico.
        ReatorFacade principal = reatores.get(0);

        // Leitura inicial de todos: o painel já abre com todos os reatores e o T01 com os parâmetros RF-1.
        SimuladorReatores simulador = new SimuladorReatores(reatores, setpoints, estado::isTempoRealAtivo);
        simulador.semear();

        ApiEstadoHttpServer servidor =
            new ApiEstadoHttpServer(estado, alarmeFacade, principal, acesso, historico, operadorDeServico, registro, PORTA);
        Map<String, ReatorFacade> porId = new LinkedHashMap<>();
        reatores.forEach(reator -> porId.put(reator.getReatorId(), reator));
        servidor.registrarReatores(porId, reatorId -> simulador.segurar(reatorId, SimuladorReatores.SEGURAR_CENARIO_MS));
        // #115: turno do operador confirmado na sessao da Central (8081), nao declarado pela tela.
        servidor.usarValidadorSessao(ValidadorSessao.http(ValidadorSessao.basePadrao()), null);
        servidor.iniciar();

        // Só publica enquanto o tempo real estiver ligado (POST /api/tempo-real/iniciar).
        simulador.iniciar();

        // #96: reator incluído, ajustado ou desativado na tela Reatores (Central, 8081) entra aqui em
        // até INTERVALO_CADASTRO, sem reiniciar o núcleo.
        new SincronizadorCadastroReatores(cadastro, eventBus, simulador, cadastrados, porId, servidor::atualizarReatores)
            .iniciar(INTERVALO_CADASTRO);

        // RF10 / #99: o protocolo de contingência é ativado na Central (8081, com digital). O núcleo
        // busca os protocolos na Central e publica a ativação/encerramento no EventBus; o
        // EstadoAgregador pausa a simulação e as rotas de rotina e novos acessos ficam travados.
        // Quando buscar (#108):
        // - Postgres: na hora em que o trigger do banco avisa (LISTEN), sem polling;
        // - H2: não há LISTEN/NOTIFY, então consulta a cada segundo, como antes.
        acesso.bloquearDuranteContingencia(estado::isContingenciaAtiva);
        FonteHttpContingencia central = new FonteHttpContingencia();
        SincronizadorContingencia sincronizador = new SincronizadorContingencia(eventBus, central);
        ConexaoBanco bancoContingencia = ConexaoBanco.padrao();
        if (bancoContingencia.isPostgres()) {
            new OuvinteContingenciaBanco(bancoContingencia, sincronizador).iniciar();
        } else {
            sincronizador.iniciar(Duration.ofSeconds(1));
        }
        System.out.println("[CONTINGENCIA] Acompanhando protocolos em " + central.getOrigem());

        System.out.println("[API ESTADO] " + reatores.size() + " reatores (cadastro em " + CadastroReatores.TABELA_REATOR
            + "): " + String.join(", ", porId.keySet()));
        System.out.println("[API ESTADO] Pressione CTRL+C para encerrar.");
    }
}
