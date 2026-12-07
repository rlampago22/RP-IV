package br.edu.unipampa.usina.app.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Paleta SCADA Dark, tipografia e helpers de estilo compartilhados pelos painéis da
 * Central de Supervisão (ver {@code docs/marco2/04-padroes-projeto.md}, seção 5 —
 * extraído de {@code SistemaMvpUI} para que os painéis Swing não dependam uns dos
 * outros para desenhar com a mesma cara.
 */
public final class EstiloScada {
    public static final Color BG_MAIN       = new Color(11, 15, 25);     // #0B0F19
    public static final Color BG_CARD       = new Color(19, 28, 46);     // #131C2E
    public static final Color BG_CARD_LIGHT = new Color(26, 38, 62);     // #1A263E
    public static final Color BORDER_SUBTLE = new Color(34, 49, 79);     // #22314F
    public static final Color BORDER_ACTIVE = new Color(56, 189, 248);    // #38BDF8

    public static final Color TEXT_PRIMARY  = new Color(248, 250, 252);   // #F8FAFC
    public static final Color TEXT_MUTED    = new Color(148, 163, 184);   // #94A3B8
    public static final Color TEXT_DIM      = new Color(100, 116, 139);   // #64748B

    public static final Color ACCENT_EMERALD = new Color(16, 185, 129);   // Normal / Seguro
    public static final Color ACCENT_CYAN    = new Color(6, 182, 212);    // Telemetria / Fluxo
    public static final Color ACCENT_AMBER   = new Color(245, 158, 11);   // Atenção / Observação
    public static final Color ACCENT_CRIMSON = new Color(239, 68, 68);    // Alarme / Crítico
    public static final Color ACCENT_PURPLE  = new Color(168, 85, 247);   // Exceção / Manutenção

    public static final Font FONT_HEADER_TITLE = new Font("Segoe UI", Font.BOLD, 22);
    public static final Font FONT_CARD_TITLE   = new Font("Segoe UI", Font.BOLD, 13);
    public static final Font FONT_LABEL        = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_NUMERIC      = new Font("Consolas", Font.BOLD, 16);
    public static final Font FONT_METRIC_VAL   = new Font("Consolas", Font.BOLD, 22);
    public static final Font FONT_TABLE        = new Font("Segoe UI", Font.PLAIN, 12);
    public static final Font FONT_BADGE        = new Font("Segoe UI", Font.BOLD, 11);

    public static final DateTimeFormatter HORA =
        DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private EstiloScada() {}

    public static double numero(JSpinner spinner) {
        return ((Number) spinner.getValue()).doubleValue();
    }

    public static JSpinner spinner(double valor, double min, double max, double passo) {
        return new JSpinner(new SpinnerNumberModel(valor, min, max, passo));
    }

    public static void estilizarSpinner(JSpinner spinner) {
        spinner.setPreferredSize(new Dimension(100, 30));
        spinner.setFont(FONT_NUMERIC);
        spinner.setBorder(BorderFactory.createLineBorder(BORDER_SUBTLE));
        Component editor = spinner.getEditor();
        if (editor instanceof JSpinner.DefaultEditor defaultEditor) {
            defaultEditor.getTextField().setBackground(BG_CARD_LIGHT);
            defaultEditor.getTextField().setForeground(TEXT_PRIMARY);
            defaultEditor.getTextField().setCaretColor(TEXT_PRIMARY);
            defaultEditor.getTextField().setHorizontalAlignment(SwingConstants.RIGHT);
        }
    }

    public static JLabel metricLabel(String texto, Color cor) {
        JLabel label = new JLabel(texto);
        label.setFont(FONT_METRIC_VAL);
        label.setForeground(cor);
        return label;
    }
}
