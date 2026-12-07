package br.edu.unipampa.usina.historicooperacional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Issue #115 — o resumo operacional que acompanha o "Relatório do dia": estatística dos 4
 * parâmetros, tempo em cada status, ocorrências de alarme, falhas de sensor e quem operou.
 *
 * <p><b>Quem operou</b> é uma linha do tempo de turnos: leituras seguidas com o mesmo operador de
 * serviço. Um trecho sem operador (nome vazio) vira turno próprio — o relatório mostra "sem
 * operador logado" com início e fim, em vez de esconder que houve leitura sem responsável.
 *
 * <p>Calculado aqui, sobre o conjunto <b>completo</b> do período, e não no navegador: a consulta
 * da tela corta em {@link RegistroHistorico#LIMITE_PADRAO} linhas, e um dia inteiro de um reator
 * passa disso. Resumo feito sobre linhas cortadas sairia errado sem avisar ninguém.
 *
 * <p><b>Tempo</b> é medido entre leituras consecutivas do mesmo reator e atribuído ao status da
 * primeira. Um intervalo maior que {@link #LACUNA} é o sistema desligado, não operação: não conta
 * tempo e encerra a ocorrência aberta — senão uma noite com o núcleo parado viraria "8 h em
 * alarme". Com vários reatores, os tempos são somados (horas-reator).
 */
public final class ResumoOperacional {
    /** Acima disso entre duas leituras do mesmo reator, o núcleo estava parado. */
    public static final Duration LACUNA = Duration.ofMinutes(5);
    /** Teto da lista de ocorrências; o total vem à parte para a tela avisar o corte. */
    public static final int OCORRENCIAS_MAXIMAS = 100;
    /** Teto da linha do tempo de turnos, pelo mesmo motivo. */
    public static final int TURNOS_MAXIMOS = 100;

    public record Estatistica(double minimo, double media, double maximo) { }

    public record Ocorrencia(String reatorId, Instant inicio, Instant fim, String piorStatus,
                             List<String> sensores, int leituras, boolean emAndamento) { }

    public record Turno(String nome, OperadorDeServico.Origem origem, Instant inicio, Instant fim,
                        int leituras) { }

    public record StatusNoPeriodo(int leituras, long segundos) { }

    public record Resumo(
        int leituras,
        Instant primeiraLeitura,
        Instant ultimaLeitura,
        List<String> reatores,
        Map<String, Estatistica> parametros,
        Map<String, StatusNoPeriodo> porStatus,
        List<Ocorrencia> ocorrencias,
        int totalOcorrencias,
        int leiturasComFalha,
        List<String> sensoresComFalha,
        List<Turno> turnos,
        int totalTurnos
    ) { }

    private ResumoOperacional() { }

    /** {@code registros} em ordem de gravação, como {@link RegistroHistorico#exportar} devolve. */
    public static Resumo calcular(List<SnapshotOperacional> registros) {
        Map<String, Estatistica> parametros = new LinkedHashMap<>();
        if (!registros.isEmpty()) {
            parametros.put("temperatura", estatistica(registros, SnapshotOperacional::temperatura));
            parametros.put("pressao", estatistica(registros, SnapshotOperacional::pressao));
            parametros.put("radiacao", estatistica(registros, SnapshotOperacional::radiacao));
            parametros.put("fluxoResfriamento", estatistica(registros, SnapshotOperacional::fluxoResfriamento));
        }

        Map<String, int[]> leiturasPorStatus = new LinkedHashMap<>();
        Map<String, long[]> segundosPorStatus = new LinkedHashMap<>();
        for (String status : List.of("ESTAVEL", "ATENCAO", "CRITICO")) {
            leiturasPorStatus.put(status, new int[1]);
            segundosPorStatus.put(status, new long[1]);
        }

        Map<String, SnapshotOperacional> anteriorPorReator = new LinkedHashMap<>();
        Map<String, Aberta> abertaPorReator = new LinkedHashMap<>();
        List<Ocorrencia> ocorrencias = new ArrayList<>();
        Set<String> sensoresComFalha = new LinkedHashSet<>();
        int leiturasComFalha = 0;
        List<Turno> turnos = new ArrayList<>();
        SnapshotOperacional anteriorGeral = null;
        Set<String> reatores = new LinkedHashSet<>();

        for (SnapshotOperacional atual : registros) {
            String reator = atual.reatorId();
            reatores.add(reator);
            String status = atual.statusDerivado();
            leiturasPorStatus.get(status)[0]++;

            SnapshotOperacional anterior = anteriorPorReator.put(reator, atual);
            boolean continua = anterior != null
                && Duration.between(anterior.instante(), atual.instante()).compareTo(LACUNA) <= 0;
            if (continua) {
                segundosPorStatus.get(anterior.statusDerivado())[0] +=
                    Duration.between(anterior.instante(), atual.instante()).toSeconds();
            }

            Aberta aberta = abertaPorReator.get(reator);
            if (aberta != null && (!continua || "ESTAVEL".equals(status))) {
                ocorrencias.add(aberta.fechar(false));
                abertaPorReator.remove(reator);
                aberta = null;
            }
            if (!"ESTAVEL".equals(status)) {
                if (aberta == null) {
                    aberta = new Aberta(reator, atual.instante());
                    abertaPorReator.put(reator, aberta);
                }
                aberta.somar(atual, status);
            }

            if (atual.temFalhaDeSensor()) {
                leiturasComFalha++;
                for (String sensor : atual.sensoresEmFalha()) {
                    sensoresComFalha.add(reator + " " + sensor);
                }
            }

            // Turno: mesmo operador e sem lacuna desde a leitura anterior (de qualquer reator).
            Turno ultimo = turnos.isEmpty() ? null : turnos.get(turnos.size() - 1);
            boolean mesmoTurno = ultimo != null
                && ultimo.nome().equals(atual.operador())
                && ultimo.origem() == atual.origemOperador()
                && Duration.between(anteriorGeral.instante(), atual.instante()).compareTo(LACUNA) <= 0;
            if (mesmoTurno) {
                turnos.set(turnos.size() - 1,
                    new Turno(ultimo.nome(), ultimo.origem(), ultimo.inicio(), atual.instante(), ultimo.leituras() + 1));
            } else {
                turnos.add(new Turno(atual.operador(), atual.origemOperador(), atual.instante(), atual.instante(), 1));
            }
            anteriorGeral = atual;
        }
        // Ocorrência ainda aberta no fim do período: o reator terminou o recorte fora do estável.
        for (Aberta aberta : abertaPorReator.values()) {
            ocorrencias.add(aberta.fechar(true));
        }
        ocorrencias.sort((a, b) -> a.inicio().compareTo(b.inicio()));

        Map<String, StatusNoPeriodo> porStatus = new LinkedHashMap<>();
        for (String status : leiturasPorStatus.keySet()) {
            porStatus.put(status, new StatusNoPeriodo(leiturasPorStatus.get(status)[0], segundosPorStatus.get(status)[0]));
        }

        return new Resumo(
            registros.size(),
            registros.isEmpty() ? null : registros.get(0).instante(),
            registros.isEmpty() ? null : registros.get(registros.size() - 1).instante(),
            List.copyOf(reatores),
            parametros,
            porStatus,
            List.copyOf(ocorrencias.subList(0, Math.min(ocorrencias.size(), OCORRENCIAS_MAXIMAS))),
            ocorrencias.size(),
            leiturasComFalha,
            List.copyOf(sensoresComFalha),
            List.copyOf(turnos.subList(0, Math.min(turnos.size(), TURNOS_MAXIMOS))),
            turnos.size()
        );
    }

    private static Estatistica estatistica(List<SnapshotOperacional> registros,
                                           ToDoubleFunction<SnapshotOperacional> valor) {
        double minimo = Double.POSITIVE_INFINITY;
        double maximo = Double.NEGATIVE_INFINITY;
        double soma = 0;
        for (SnapshotOperacional registro : registros) {
            double v = valor.applyAsDouble(registro);
            minimo = Math.min(minimo, v);
            maximo = Math.max(maximo, v);
            soma += v;
        }
        return new Estatistica(minimo, soma / registros.size(), maximo);
    }

    /** Ocorrência em construção: leituras consecutivas do mesmo reator fora do estável. */
    private static final class Aberta {
        private final String reatorId;
        private final Instant inicio;
        private Instant fim;
        private String pior = "ATENCAO";
        private final Set<String> sensores = new LinkedHashSet<>();
        private int leituras;

        Aberta(String reatorId, Instant inicio) {
            this.reatorId = reatorId;
            this.inicio = inicio;
            this.fim = inicio;
        }

        void somar(SnapshotOperacional leitura, String status) {
            fim = leitura.instante();
            leituras++;
            if ("CRITICO".equals(status)) {
                pior = "CRITICO";
            }
            sensores.addAll(leitura.sensoresEmAlarme());
            sensores.addAll(leitura.sensoresReconhecidos());
            sensores.addAll(leitura.sensoresEmObservacao());
        }

        Ocorrencia fechar(boolean emAndamento) {
            return new Ocorrencia(reatorId, inicio, fim, pior, List.copyOf(sensores), leituras, emAndamento);
        }
    }
}
