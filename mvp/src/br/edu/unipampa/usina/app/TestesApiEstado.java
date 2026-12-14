package br.edu.unipampa.usina.app;

import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.alarmes.AlarmeFactory;
import br.edu.unipampa.usina.alarmes.AvaliadorFaixaSegura;
import br.edu.unipampa.usina.apiestado.AlarmeEstado;
import br.edu.unipampa.usina.apiestado.CenariosMedicao;
import br.edu.unipampa.usina.apiestado.EstadoAgregador;
import br.edu.unipampa.usina.apiestado.EstadoJson;
import br.edu.unipampa.usina.apiestado.EstadoSnapshot;
import br.edu.unipampa.usina.apiestado.EventoEstado;
import br.edu.unipampa.usina.apiestado.SensorEstado;
import br.edu.unipampa.usina.apiestado.StatusReator;
import br.edu.unipampa.usina.controlereator.ReatorFacade;
import br.edu.unipampa.usina.controlereator.Sensor;
import br.edu.unipampa.usina.infraestruturaeventos.EventBus;

import java.util.List;
import java.util.Optional;

/**
 * Testes do EstadoAgregador/EstadoJson (débito issue #41 + issue #44 + S4 #50):
 * confirma que o estado exposto em /api/estado é derivado apenas dos eventos do EventBus,
 * sem depender diretamente de ReatorFacade/AlarmeFacade (regra EDA).
 */
public final class TestesApiEstado {
    private TestesApiEstado() {}

    public static void main(String[] args) {
        System.out.println("================================================================================");
        System.out.println(" TESTES DA API DE ESTADO (EstadoAgregador -> contrato JSON do T01 Overview)");
        System.out.println("================================================================================");

        EventBus eventBus = new EventBus();
        EstadoAgregador estado = new EstadoAgregador(eventBus);
        AlarmeFacade alarmes = new AlarmeFacade(eventBus, new AvaliadorFaixaSegura(), new AlarmeFactory());
        ReatorFacade reator = new ReatorFacade(eventBus);

        reator.registrarSensor(new Sensor(1L, "TEMPERATURA", "Celsius", 0.0, 350.0, 20.0, 325.0));
        reator.registrarSensor(new Sensor(2L, "PRESSAO", "bar", 0.0, 160.0, 10.0, 155.0));
        reator.registrarSensor(new Sensor(3L, "RADIACAO", "mSv/h", 0.0, 5.0, 0.1, 4.2));
        reator.registrarSensor(new Sensor(4L, "FLUXO_RESFRIAMENTO", "m3/h", 500.0, 1500.0, 600.0, 1400.0));

        // 1. Estado inicial: sem sensores/alarmes, ESTAVEL.
        exigir(estado.snapshot().status() == StatusReator.ESTAVEL, "Estado inicial deve ser ESTAVEL.");
        exigir(estado.snapshot().sensores().isEmpty(), "Estado inicial nao deve ter sensores.");

        // 2. MedicaoRegistrada segura atualiza o sensor sem alarme.
        reator.receberLeitura(1L, 300.0);
        exigir(estado.snapshot().sensores().size() == 1, "Deve existir 1 sensor apos a primeira leitura.");
        exigir(estado.snapshot().contadores().medicoes() == 1, "Contador de medicoes deve ser 1.");
        exigir(estado.snapshot().status() == StatusReator.ESTAVEL, "Leitura segura nao deve mudar o status.");
        exigir(estado.snapshot().sensores().get(0).historico().equals(List.of(300.0)),
            "Historico do sensor deve conter a leitura.");

        // 3. ObservacaoRegistrada (Fluxo Alternativo 1) muda o badge para ATENCAO.
        reator.receberLeitura(1L, 328.0); // dentro do limite seguro, fora da faixa ideal de atencao
        exigir(estado.snapshot().status() == StatusReator.ATENCAO, "Observacao preventiva deve mudar o status para ATENCAO.");
        AlarmeEstado alarmeAtencao = estado.snapshot().alarmes().stream()
            .filter(a -> "ATENCAO".equals(a.severidade()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("A observacao deve emitir alarme com severidade ATENCAO."));
        exigir("ATIVO".equals(alarmeAtencao.status()), "Alarme de atencao deve iniciar ATIVO.");
        exigir(alarmes.reconhecerAlarme(alarmeAtencao.id(), "Operador Teste", "Validando atencao"),
            "Alarme de atencao deve seguir o ciclo de reconhecimento.");
        exigir(alarmes.resolverAlarme(alarmeAtencao.id(), "Engenheiro Teste", "Leitura normalizada"),
            "Alarme de atencao deve seguir o ciclo de resolucao.");
        exigir("ATENCAO".equals(estado.snapshot().alarmes().stream()
                .filter(a -> a.id().equals(alarmeAtencao.id()))
                .findFirst()
                .orElseThrow()
                .severidade()),
            "Reconhecer e resolver nao deve alterar a severidade do alarme.");

        // 4. Leitura violando o limiar critico gera AlarmeEmitido -> status CRITICO.
        reator.receberLeitura(2L, 200.0);
        EstadoSnapshot comAlarme = estado.snapshot();
        exigir(comAlarme.status() == StatusReator.CRITICO, "Alarme ativo deve mudar o status para CRITICO.");
        exigir(comAlarme.contadores().alarmes() == 2, "Contador deve incluir alarmes de atencao e criticos.");
        exigir(!comAlarme.alarmes().isEmpty(), "Lista de alarmes nao deve estar vazia.");

        AlarmeEstado alarmeAtivo = comAlarme.alarmes().stream()
            .filter(a -> "CRITICA".equals(a.severidade()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Leitura critica deve emitir alarme CRITICA."));
        exigir("ATIVO".equals(alarmeAtivo.status()), "Alarme recem-emitido deve estar ATIVO.");

        // 5. Reconhecer o alarme via AlarmeFacade deve refletir no estado (RECONHECIDO -> ATENCAO).
        boolean reconhecido = alarmes.reconhecerAlarme(alarmeAtivo.id(), "Operador Teste", "Validando cenario de teste");
        exigir(reconhecido, "Reconhecimento do alarme deve ter sucesso.");
        exigir(estado.snapshot().status() == StatusReator.ATENCAO, "Alarme reconhecido (nao resolvido) deve manter status ATENCAO.");

        // 6. Resolver o alarme deve limpar o estado critico/atencao ligado a ele.
        boolean resolvido = alarmes.resolverAlarme(alarmeAtivo.id(), "Engenheiro Teste", "Pressao normalizada");
        exigir(resolvido, "Resolucao do alarme deve ter sucesso.");
        Optional<AlarmeEstado> alarmeFinal = estado.snapshot().alarmes().stream()
            .filter(a -> a.id().equals(alarmeAtivo.id()))
            .findFirst();
        exigir(alarmeFinal.isPresent() && "RESOLVIDO".equals(alarmeFinal.get().status()),
            "Alarme deve constar como RESOLVIDO apos a resolucao.");
        exigir(alarmeFinal.isPresent()
                && "Engenheiro Teste".equals(alarmeFinal.get().resolvidoPor())
                && alarmeFinal.get().resolvidoEm() != null,
            "Estado deve preservar responsavel e instante da resolucao.");

        // 7. Timeline mantem o limite de eventos mais recentes primeiro.
        List<EventoEstado> eventos = estado.snapshot().eventos();
        exigir(!eventos.isEmpty(), "Timeline de eventos nao deve estar vazia.");
        exigir(eventos.stream().anyMatch(evento -> "ALARME_EMITIDO".equals(evento.tipo())),
            "EstadoAgregador deve observar ALARME_EMITIDO.");
        exigir(eventos.stream().anyMatch(evento -> "ALARME_RECONHECIDO".equals(evento.tipo())),
            "EstadoAgregador deve observar ALARME_RECONHECIDO.");
        exigir(eventos.stream().anyMatch(evento -> "ALARME_RESOLVIDO".equals(evento.tipo())),
            "EstadoAgregador deve observar ALARME_RESOLVIDO.");

        // 8. Seed Normal (#50): 6 leituras previsiveis + historico no JSON.
        CenariosMedicao.aplicarNormal(reator);
        EstadoSnapshot aposNormal = estado.snapshot();
        exigir(aposNormal.status() == StatusReator.ESTAVEL, "Seed Normal deve deixar status ESTAVEL.");
        SensorEstado tempNormal = aposNormal.sensores().stream()
            .filter(s -> s.id() == 1L)
            .findFirst()
            .orElseThrow();
        exigir(tempNormal.valor() == 310.5, "Seed Normal: temperatura final deve ser 310.5.");
        exigir(tempNormal.historico().size() == 6, "Seed Normal: historico deve ter 6 amostras.");
        exigir(tempNormal.historico().get(5) == 310.5, "Seed Normal: ultima amostra = valor atual.");

        // 9. Seed Observacao (#50): temperatura 328 -> ATENCAO.
        CenariosMedicao.aplicarObservacao(reator);
        EstadoSnapshot aposObs = estado.snapshot();
        exigir(aposObs.status() == StatusReator.ATENCAO, "Seed Observacao deve deixar status ATENCAO.");
        SensorEstado tempObs = aposObs.sensores().stream()
            .filter(s -> s.id() == 1L)
            .findFirst()
            .orElseThrow();
        exigir(tempObs.valor() == 328.0, "Seed Observacao: temperatura final deve ser 328.0.");

        // 10. Contrato JSON deve ser gerado sem lançar excecao e conter os campos obrigatorios.
        String json = EstadoJson.escrever(estado.snapshot());
        exigir(json.contains("\"status\":"), "JSON deve conter o campo status.");
        exigir(json.contains("\"sensores\":"), "JSON deve conter o campo sensores.");
        exigir(json.contains("\"historico\":"), "JSON deve conter o campo historico por sensor.");
        exigir(json.contains("\"alarmes\":"), "JSON deve conter o campo alarmes.");
        exigir(json.contains("\"resolvidoPor\":\"Engenheiro Teste\"")
                && json.contains("\"resolvidoEm\":"),
            "JSON deve expor responsavel e instante da resolucao do alarme.");
        exigir(json.contains("\"eventos\":"), "JSON deve conter o campo eventos.");

        System.out.println("\n[SUCESSO] Testes da API de estado (EstadoAgregador/EstadoJson + seeds #50) passaram com 100% de exito!");
    }

    private static void exigir(boolean condicao, String mensagem) {
        if (!condicao) {
            System.err.println("[FALHA] " + mensagem);
            throw new AssertionError(mensagem);
        }
        System.out.println("[OK] " + mensagem);
    }
}
