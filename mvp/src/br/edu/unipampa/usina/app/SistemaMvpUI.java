package br.edu.unipampa.usina.app;

import br.edu.unipampa.usina.app.ui.BarraAcoes;
import br.edu.unipampa.usina.app.ui.Cabecalho;
import br.edu.unipampa.usina.app.ui.ControladorCentral;
import br.edu.unipampa.usina.app.ui.PainelEventosAlarmes;
import br.edu.unipampa.usina.app.ui.PainelTelemetria;
import br.edu.unipampa.usina.infraestruturaeventos.AlarmeEmitido;
import br.edu.unipampa.usina.infraestruturaeventos.AlarmeReconhecido;
import br.edu.unipampa.usina.infraestruturaeventos.AlarmeResolvido;
import br.edu.unipampa.usina.infraestruturaeventos.EventoDominio;
import br.edu.unipampa.usina.infraestruturaeventos.FalhaSensorDetectada;
import br.edu.unipampa.usina.infraestruturaeventos.MedicaoRegistrada;
import br.edu.unipampa.usina.infraestruturaeventos.ObservacaoRegistrada;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Random;

import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_MAIN;
import static br.edu.unipampa.usina.app.ui.EstiloScada.HORA;

/**
 * Interface gráfica moderna e de alta fidelidade visual para a Central de Supervisão
 * do Reator Nuclear 01 (MVP de Análise e Projeto de Software).
 * Paleta SCADA Dark, animações suaves do núcleo e telemetria completa.
 *
 * <p>Classe fina (MVC/MVP — ver {@code docs/marco2/04-padroes-projeto.md}, seção 5): só monta
 * a {@link JFrame} a partir dos painéis em {@code br.edu.unipampa.usina.app.ui} e liga seus
 * callbacks ao {@link ControladorCentral}, que concentra o {@code EventBus}/fachadas. Nenhuma
 * regra de negócio mora mais aqui.
 */
public final class SistemaMvpUI extends JFrame {
    private final ControladorCentral controlador = new ControladorCentral();

    private final Cabecalho cabecalho = new Cabecalho();
    private final PainelTelemetria painelTelemetria = new PainelTelemetria();
    private final PainelEventosAlarmes painelEventos =
        new PainelEventosAlarmes(this::reconhecerAlarmeAcao, this::resolverAlarmeAcao);
    private final BarraAcoes barraAcoes = new BarraAcoes(
        this::toggleTempoReal,
        e -> cenario(310.5, 155.0, 2.4, 1100.0),
        e -> cenario(328.0, 155.0, 2.4, 1100.0),
        e -> cenario(372.0, 155.0, 8.4, 420.0),
        this::cenarioFalhaSensor,
        e -> registrarLeituras(),
        this::abrirLog
    );

    private final Timer timerTempoReal;
    private boolean tempoRealAtivo = false;
    private final Random random = new Random();

    public SistemaMvpUI() {
        super("Central de Supervisão SCADA — Reator Nuclear 01");
        controlador.assinarEventos(this::receberEventoNaTela);

        timerTempoReal = new Timer(1500, this::executarTickTempoReal);

        configurarJanela();
        montarInterface();
        atualizarMetricas();
    }

    private void configurarJanela() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Rectangle areaUtil = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int largura = Math.max(1020, Math.min(1380, areaUtil.width - 24));
        int altura = Math.max(680, Math.min(840, areaUtil.height - 24));
        setSize(largura, altura);
        setMinimumSize(new Dimension(1000, 660));
        setLocation(
            areaUtil.x + Math.max(0, (areaUtil.width - largura) / 2),
            areaUtil.y + Math.max(0, (areaUtil.height - altura) / 2)
        );
        getContentPane().setBackground(BG_MAIN);
    }

    private void montarInterface() {
        JPanel raiz = new JPanel(new BorderLayout(0, 14));
        raiz.setBackground(BG_MAIN);
        raiz.setBorder(new EmptyBorder(16, 20, 16, 20));

        raiz.add(cabecalho, BorderLayout.NORTH);
        raiz.add(conteudo(), BorderLayout.CENTER);
        raiz.add(barraAcoes, BorderLayout.SOUTH);

        setContentPane(raiz);
    }

    private JPanel conteudo() {
        JPanel painel = new JPanel(new GridBagLayout());
        painel.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1.0;

        c.gridx = 0;
        c.weightx = 0.33;
        c.insets = new Insets(0, 0, 0, 14);
        painel.add(painelTelemetria, c);

        c.gridx = 1;
        c.weightx = 0.67;
        c.insets = new Insets(0, 0, 0, 0);
        painel.add(painelEventos, c);
        return painel;
    }

    private void toggleTempoReal(java.awt.event.ActionEvent ignored) {
        tempoRealAtivo = !tempoRealAtivo;
        if (tempoRealAtivo) {
            timerTempoReal.start();
        } else {
            timerTempoReal.stop();
        }
        barraAcoes.atualizarBotaoTempoReal(tempoRealAtivo);
    }

    private void executarTickTempoReal(java.awt.event.ActionEvent ignored) {
        double t = painelTelemetria.temperatura() + (random.nextDouble() - 0.49) * 0.8;
        double p = painelTelemetria.pressao() + (random.nextDouble() - 0.49) * 0.6;
        double r = Math.max(0.1, painelTelemetria.radiacao() + (random.nextDouble() - 0.49) * 0.1);
        double f = painelTelemetria.fluxoResfriamento() + (random.nextDouble() - 0.49) * 15.0;

        cenario(
            Math.round(t * 10.0) / 10.0,
            Math.round(p * 10.0) / 10.0,
            Math.round(r * 10.0) / 10.0,
            Math.round(f * 10.0) / 10.0
        );
    }

    private void cenario(double temperatura, double pressao, double radiacao, double fluxoResfriamento) {
        painelTelemetria.definirValores(temperatura, pressao, radiacao, fluxoResfriamento);
        registrarLeituras();
    }

    private void cenarioFalhaSensor(java.awt.event.ActionEvent ignored) {
        controlador.simularFalhaSensor(ControladorCentral.SENSOR_PRESSAO, "Falha de comunicacao / timeout de telemetria");
        atualizarMetricas();
    }

    private void reconhecerAlarmeAcao() {
        if (controlador.alarmesPendentes().isEmpty()) {
            JOptionPane.showMessageDialog(this, "Não há alarmes ativos aguardando validação.", "Status", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        controlador.reconhecerAlarmesPendentes("Operador de Reator", "Alerta validado no painel; equipe em ação corretiva.");
        cabecalho.atualizarStatus("● ALARME RECONHECIDO (EM TRATAMENTO)", new Color(120, 53, 15), new Color(253, 230, 138));
        atualizarMetricas();
    }

    private void resolverAlarmeAcao() {
        if (controlador.alarmesPendentes().isEmpty()) {
            JOptionPane.showMessageDialog(this, "Nenhum alarme pendente para encerramento.", "Status", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        controlador.resolverAlarmesPendentes("Engenheiro de Seguranca", "Resfriamento restabelecido e parametros estabilizados.");
        painelTelemetria.definirValores(310.5, 155.0, 2.4, 1100.0);
        registrarLeituras();

        cabecalho.atualizarStatus("● SISTEMA OPERACIONAL ESTÁVEL", new Color(6, 78, 59), new Color(167, 243, 208));
        painelTelemetria.setCritico(false);
        atualizarMetricas();
    }

    private void registrarLeituras() {
        try {
            controlador.registrarLeituras(
                painelTelemetria.temperatura(),
                painelTelemetria.pressao(),
                painelTelemetria.radiacao(),
                painelTelemetria.fluxoResfriamento()
            );
            atualizarMetricas();
        } catch (RuntimeException error) {
            JOptionPane.showMessageDialog(this, error.getMessage(), "Leitura Rejeitada", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void receberEventoNaTela(EventoDominio evento) {
        String origem = "SISTEMA";
        String detalhes = evento.resumo();

        if (evento instanceof MedicaoRegistrada medicao) {
            origem = "SENSOR " + medicao.sensorId();
        } else if (evento instanceof ObservacaoRegistrada obs) {
            origem = "OBSERVACAO " + obs.sensorId();
        } else if (evento instanceof FalhaSensorDetectada falha) {
            origem = "MANUTENÇÃO";
            painelEventos.registrarMensagemAlarme(
                HORA.format(falha.ocorridoEm()) + " [ALERTA TÉCNICO] " + falha.resumo() + "\n"
            );
        } else if (evento instanceof AlarmeEmitido alarme) {
            origem = "ALARME " + alarme.alarmeId();
            painelEventos.registrarMensagemAlarme(
                HORA.format(alarme.ocorridoEm()) + " [CRÍTICO] " + alarme.mensagem()
                    + " -> " + String.join(" / ", alarme.destinatarios()) + "\n"
            );
            cabecalho.atualizarStatus("● ALARME CRÍTICO ATIVO", new Color(127, 29, 29), new Color(254, 202, 202));
            painelTelemetria.setCritico(true);
        } else if (evento instanceof AlarmeReconhecido rec) {
            origem = "OPERADOR";
            painelEventos.registrarMensagemAlarme(
                HORA.format(rec.ocorridoEm()) + " [RECONHECIDO] Alarme " + rec.alarmeId() + " por " + rec.operador() + "\n"
            );
        } else if (evento instanceof AlarmeResolvido res) {
            origem = "ENCERRAMENTO";
            painelEventos.registrarMensagemAlarme(
                HORA.format(res.ocorridoEm()) + " [RESOLVIDO] Alarme " + res.alarmeId() + " -> " + res.solucao() + "\n"
            );
        }

        boolean integra = controlador.calcularMetricas().integridadeOk();
        painelEventos.adicionarEvento(HORA.format(evento.ocorridoEm()), evento.tipo(), origem, detalhes, integra);
        atualizarMetricas();
    }

    private void atualizarMetricas() {
        ControladorCentral.Metricas m = controlador.calcularMetricas();
        painelEventos.atualizarMetricas(m);

        if (!m.temAlarmePendente()) {
            cabecalho.atualizarStatus("● SISTEMA OPERACIONAL ESTÁVEL", new Color(6, 78, 59), new Color(167, 243, 208));
            painelTelemetria.setCritico(false);
        } else if (!m.temAlarmeCriticoAtivo()) {
            cabecalho.atualizarStatus("● ALARME RECONHECIDO (EM TRATAMENTO)", new Color(120, 53, 15), new Color(253, 230, 138));
        }
    }

    private void abrirLog(java.awt.event.ActionEvent ignored) {
        try {
            if (!controlador.possuiTrilhaAuditoria()) {
                JOptionPane.showMessageDialog(this, "Registre uma leitura antes de abrir o log.", "Auditoria Vazia", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            // A trilha vive no banco; exporta uma cópia em texto só para leitura.
            Path copia = controlador.exportarAuditoria(Path.of("dados", "auditoria-exportada.txt"));
            java.awt.Desktop.getDesktop().open(copia.toFile());
        } catch (IOException | IllegalStateException error) {
            JOptionPane.showMessageDialog(this, error.getMessage(), "Falha ao abrir log", JOptionPane.ERROR_MESSAGE);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            new SistemaMvpUI().setVisible(true);
        });
    }
}
