package br.edu.unipampa.usina.app.ui;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;

import static br.edu.unipampa.usina.app.ui.ComponentesScada.ReactorCoreHUD;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.RoundedPanel;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.SensorLevelBar;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_AMBER;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_CRIMSON;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_CYAN;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_EMERALD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_CARD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BORDER_SUBTLE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.FONT_CARD_TITLE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_MUTED;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_PRIMARY;
import static br.edu.unipampa.usina.app.ui.EstiloScada.estilizarSpinner;
import static br.edu.unipampa.usina.app.ui.EstiloScada.numero;
import static br.edu.unipampa.usina.app.ui.EstiloScada.spinner;

/**
 * Coluna de telemetria da Central: o HUD do núcleo do reator e os 4 cards de sensor exigidos
 * pelo RF-1/UC01 (temperatura, pressão, radiação, fluxo de resfriamento), cada um com spinner
 * de entrada e barra de nível. Não conhece o {@link ControladorCentral} — só expõe os valores
 * atuais para quem orquestra a tela decidir quando registrar leituras.
 */
public final class PainelTelemetria extends JPanel {
    private final ReactorCoreHUD painelReator = new ReactorCoreHUD();

    private final JSpinner temperatura = spinner(310.5, -50.0, 500.0, 0.5);
    private final JSpinner pressao = spinner(155.0, 0.0, 300.0, 0.5);
    private final JSpinner radiacao = spinner(2.4, 0.0, 50.0, 0.1);
    private final JSpinner fluxoResfriamento = spinner(1100.0, 200.0, 2500.0, 10.0);

    private final SensorLevelBar barTemperatura = new SensorLevelBar(0.0, 350.0, 320.0, "°C", ACCENT_EMERALD);
    private final SensorLevelBar barPressao = new SensorLevelBar(0.0, 160.0, 150.0, "bar", ACCENT_AMBER);
    private final SensorLevelBar barRadiacao = new SensorLevelBar(0.0, 5.0, 4.0, "mSv/h", ACCENT_CRIMSON);
    private final SensorLevelBar barFluxo = new SensorLevelBar(500.0, 1500.0, 1400.0, "m³/h", ACCENT_CYAN);

    public PainelTelemetria() {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));

        painelReator.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(painelReator);
        add(strut(10));

        add(sensorCard("TEMPERATURA NÚCLEO", "01", "°C", temperatura, barTemperatura, ACCENT_EMERALD));
        add(strut(8));
        add(sensorCard("PRESSÃO CIRCUITO", "02", "bar", pressao, barPressao, ACCENT_AMBER));
        add(strut(8));
        add(sensorCard("RADIAÇÃO CONTENÇÃO", "03", "mSv/h", radiacao, barRadiacao, ACCENT_CRIMSON));
        add(strut(8));
        add(sensorCard("FLUXO RESFRIAMENTO", "04", "m³/h", fluxoResfriamento, barFluxo, ACCENT_CYAN));
    }

    private static Component strut(int altura) {
        Component strut = Box.createVerticalStrut(altura);
        ((javax.swing.JComponent) strut).setAlignmentX(Component.LEFT_ALIGNMENT);
        return strut;
    }

    public double temperatura() {
        return numero(temperatura);
    }

    public double pressao() {
        return numero(pressao);
    }

    public double radiacao() {
        return numero(radiacao);
    }

    public double fluxoResfriamento() {
        return numero(fluxoResfriamento);
    }

    public void definirValores(double t, double p, double r, double f) {
        temperatura.setValue(t);
        pressao.setValue(p);
        radiacao.setValue(r);
        fluxoResfriamento.setValue(f);
    }

    public void setCritico(boolean critico) {
        painelReator.setCritico(critico);
    }

    private JPanel sensorCard(String nome, String idTag, String unidade, JSpinner spinner, SensorLevelBar bar, Color acento) {
        RoundedPanel card = new RoundedPanel(12, BG_CARD, BORDER_SUBTLE);
        card.setLayout(new BorderLayout(8, 6));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 76));
        card.setBorder(new EmptyBorder(8, 12, 8, 12));

        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.setOpaque(false);

        JPanel info = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        info.setOpaque(false);

        javax.swing.JLabel tag = new javax.swing.JLabel("[" + idTag + "]");
        tag.setFont(new Font("Consolas", Font.BOLD, 11));
        tag.setForeground(acento);

        javax.swing.JLabel lblNome = new javax.swing.JLabel(nome);
        lblNome.setFont(FONT_CARD_TITLE);
        lblNome.setForeground(TEXT_PRIMARY);

        javax.swing.JLabel lblUnidade = new javax.swing.JLabel("(" + unidade + ")");
        lblUnidade.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lblUnidade.setForeground(TEXT_MUTED);

        info.add(tag);
        info.add(lblNome);
        info.add(lblUnidade);

        estilizarSpinner(spinner);

        top.add(info, BorderLayout.WEST);
        top.add(spinner, BorderLayout.EAST);

        card.add(top, BorderLayout.NORTH);
        card.add(bar, BorderLayout.CENTER);

        spinner.addChangeListener(e -> bar.setValor(numero(spinner)));
        bar.setValor(numero(spinner));

        return card;
    }
}
