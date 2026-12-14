package br.edu.unipampa.usina.app;

import br.edu.unipampa.usina.alarmes.Alarme;
import br.edu.unipampa.usina.alarmes.AlarmeFacade;
import br.edu.unipampa.usina.alarmes.AlarmeFactory;
import br.edu.unipampa.usina.alarmes.AvaliadorFaixaSegura;
import br.edu.unipampa.usina.alarmes.RegistroAlarme;
import br.edu.unipampa.usina.alarmes.SeveridadeAlarme;
import br.edu.unipampa.usina.infraestruturaeventos.EventBus;
import br.edu.unipampa.usina.infraestruturaeventos.MedicaoRegistrada;
import br.edu.unipampa.usina.persistencia.ConexaoBanco;
import br.edu.unipampa.usina.segurancaacesso.AcessoFacade;
import br.edu.unipampa.usina.segurancaacesso.RegistroAcesso;
import br.edu.unipampa.usina.segurancaacesso.RegistroAcessoRepositorio;

import java.time.Instant;
import java.util.List;

/**
 * RF05/RF08/RNF09 (#122) — alarme e registro de acesso persistem em banco e recarregam depois de
 * reiniciar o processo, em vez de só viverem na lista em memória da facade.
 */
public final class TestesPersistenciaAlarmeAcesso {
    private TestesPersistenciaAlarmeAcesso() {}

    public static void main(String[] args) {
        System.out.println("================================================================================");
        System.out.println(" TESTES DE PERSISTENCIA DO ALARME (RF05) E DO REGISTRO DE ACESSO (RF08)");
        System.out.println("================================================================================");

        testarAlarme();
        testarAcesso();

        System.out.println("\n[SUCESSO] Persistencia de alarme e registro de acesso (RNF09) passou com 100% de exito!");
    }

    private static void testarAlarme() {
        ConexaoBanco banco = ConexaoBanco.emMemoria("testes-persistencia-alarme-" + System.nanoTime());
        EventBus bus1 = new EventBus();
        AlarmeFacade facade1 = new AlarmeFacade(
            bus1, new AvaliadorFaixaSegura(), new AlarmeFactory(), new RegistroAlarme(banco));

        MedicaoRegistrada critica = new MedicaoRegistrada(
            "R-01", Instant.now(), 1L, "TEMPERATURA", "Celsius", 360.0, 20.0, 350.0, 20.0, 340.0);
        Alarme ativo = facade1.processarAvaliacao(critica, SeveridadeAlarme.CRITICA);
        exigir(ativo != null, "Leitura critica deve abrir um alarme.");

        MedicaoRegistrada atencao = new MedicaoRegistrada(
            "R-01", Instant.now(), 2L, "PRESSAO", "bar", 145.0, 10.0, 150.0, 10.0, 140.0);
        Alarme emAtencao = facade1.processarAvaliacao(atencao, SeveridadeAlarme.ATENCAO);
        exigir(emAtencao != null, "Leitura em atencao tambem deve abrir um alarme.");

        exigir(facade1.reconhecerAlarme(emAtencao.getId(), "Operador de Teste", "Em observacao"),
            "Reconhecimento do alarme em atencao deve ser aceito.");

        MedicaoRegistrada resolvida = new MedicaoRegistrada(
            "R-01", Instant.now(), 3L, "RADIACAO", "mSv/h", 4.5, 0.0, 5.0, 0.0, 4.0);
        Alarme resolvido = facade1.processarAvaliacao(resolvida, SeveridadeAlarme.CRITICA);
        facade1.reconhecerAlarme(resolvido.getId(), "Operador de Teste", "Verificando");
        exigir(facade1.resolverAlarme(resolvido.getId(), "Engenheiro de Teste", "Normalizado"),
            "Resolucao do terceiro alarme deve ser aceita.");

        exigir(facade1.consultarAlarmes().size() == 3, "Devem existir 3 alarmes no total.");

        // "Reinicio do processo": nova facade, mesmo banco, novo RegistroAlarme.
        EventBus bus2 = new EventBus();
        AlarmeFacade facade2 = new AlarmeFacade(
            bus2, new AvaliadorFaixaSegura(), new AlarmeFactory(), new RegistroAlarme(banco));

        List<Alarme> pendentes = facade2.consultarAlarmesPendentes();
        exigir(pendentes.size() == 2, "Apos reiniciar, os 2 alarmes nao resolvidos devem voltar (RNF09).");
        exigir(pendentes.stream().anyMatch(a -> a.getId().equals(ativo.getId()) && a.isAtivo()),
            "O alarme critico ainda ativo deve voltar como ATIVO.");
        exigir(pendentes.stream().anyMatch(a -> a.getId().equals(emAtencao.getId()) && a.isReconhecido()
                && "Operador de Teste".equals(a.getOperadorReconhecimento())),
            "O alarme reconhecido deve voltar como RECONHECIDO, com quem reconheceu.");
        exigir(pendentes.stream().noneMatch(a -> a.getId().equals(resolvido.getId())),
            "O alarme ja resolvido nao deve voltar entre os pendentes.");

        // O ciclo de vida continua normalmente depois de recarregado.
        exigir(facade2.resolverAlarme(emAtencao.getId(), "Engenheiro de Teste", "Pressao normalizada"),
            "Um alarme recarregado reconhecido deve poder ser resolvido.");
        exigir(facade2.consultarAlarmesPendentes().size() == 1,
            "Depois de resolver o recarregado, so o critico original continua pendente.");
    }

    private static void testarAcesso() {
        ConexaoBanco banco = ConexaoBanco.emMemoria("testes-persistencia-acesso-" + System.nanoTime());
        EventBus bus1 = new EventBus();
        AcessoFacade facade1 = new AcessoFacade(bus1, new RegistroAcessoRepositorio(banco));

        RegistroAcesso sucesso = facade1.solicitarAcesso("OPER-01", "SALA-CONTROLE");
        RegistroAcesso falha = facade1.solicitarAcesso("GUARDA-01", "CORE-REATOR");
        exigir(facade1.listarRegistros().size() == 2, "Devem existir 2 registros antes de reiniciar.");

        // "Reinicio do processo": nova facade, mesmo banco, novo RegistroAcessoRepositorio.
        EventBus bus2 = new EventBus();
        AcessoFacade facade2 = new AcessoFacade(bus2, new RegistroAcessoRepositorio(banco));
        List<RegistroAcesso> recarregados = facade2.listarRegistros();
        exigir(recarregados.size() == 2, "Apos reiniciar, os 2 registros devem voltar (RNF09).");
        exigir(recarregados.stream().anyMatch(r -> r.getId().equals(sucesso.getId()) && "SUCESSO".equals(r.getResultado())),
            "O registro de sucesso deve voltar com o mesmo resultado.");
        exigir(recarregados.stream().anyMatch(r -> r.getId().equals(falha.getId()) && "FALHA".equals(r.getResultado())),
            "O registro de falha deve voltar com o mesmo resultado.");

        facade2.solicitarAcesso("SUP-01", "CORE-REATOR");
        exigir(facade2.listarRegistros().size() == 3, "Um novo acesso depois do recarregamento deve se somar aos antigos.");
    }

    private static void exigir(boolean condicao, String mensagem) {
        if (!condicao) {
            throw new AssertionError(mensagem);
        }
        System.out.println("[OK] " + mensagem);
    }
}
