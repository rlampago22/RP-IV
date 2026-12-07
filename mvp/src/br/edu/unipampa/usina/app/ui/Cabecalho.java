package br.edu.unipampa.usina.app.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.time.Instant;

import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_CYAN;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_CARD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BORDER_SUBTLE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.FONT_HEADER_TITLE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.HORA;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_MUTED;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_PRIMARY;

/**
 * Cabeçalho da Central: título/identificação da estação à esquerda, relógio digital e badge
 * de status do sistema à direita. O badge é atualizado de fora por quem souber o estado atual
 * (hoje, {@code SistemaMvpUI}, a partir dos eventos de domínio e de {@link ControladorCentral.Metricas}).
 */
public final class Cabecalho extends ComponentesScada.RoundedPanel {
    private final JLabel relogioDigital = new JLabel("--:--:--");
    private final JLabel statusBadge = new JLabel("● SISTEMA OPERACIONAL ESTÁVEL");

    public Cabecalho() {
        super(14, BG_CARD, BORDER_SUBTLE);
        setLayout(new BorderLayout(16, 0));
        setBorder(new EmptyBorder(12, 18, 12, 18));

        JPanel esquerda = new JPanel();
        esquerda.setOpaque(false);
        esquerda.setLayout(new BoxLayout(esquerda, BoxLayout.Y_AXIS));

        JPanel linhaBadge = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        linhaBadge.setOpaque(false);

        JLabel tagEstacao = new JLabel("USINA NUCLEAR • BLOCO DE CONTROLE R-01");
        tagEstacao.setFont(new Font("Segoe UI", Font.BOLD, 11));
        tagEstacao.setForeground(ACCENT_CYAN);
        linhaBadge.add(tagEstacao);

        JLabel titulo = new JLabel("Central Digital de Supervisão & Telemetria");
        titulo.setFont(FONT_HEADER_TITLE);
        titulo.setForeground(TEXT_PRIMARY);

        esquerda.add(linhaBadge);
        esquerda.add(Box.createVerticalStrut(2));
        esquerda.add(titulo);

        JPanel direita = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 4));
        direita.setOpaque(false);

        relogioDigital.setFont(new Font("Consolas", Font.BOLD, 17));
        relogioDigital.setForeground(TEXT_MUTED);

        statusBadge.setFont(new Font("Segoe UI", Font.BOLD, 12));
        statusBadge.setOpaque(true);
        statusBadge.setBackground(new Color(6, 78, 59));
        statusBadge.setForeground(new Color(167, 243, 208));
        statusBadge.setBorder(new EmptyBorder(7, 14, 7, 14));

        direita.add(relogioDigital);
        direita.add(statusBadge);

        add(esquerda, BorderLayout.WEST);
        add(direita, BorderLayout.EAST);

        Timer relogioTimer = new Timer(1000, e -> relogioDigital.setText(HORA.format(Instant.now())));
        relogioTimer.start();
        relogioDigital.setText(HORA.format(Instant.now()));
    }

    public void atualizarStatus(String texto, Color fundo, Color letra) {
        statusBadge.setText(texto);
        statusBadge.setBackground(fundo);
        statusBadge.setForeground(letra);
    }
}
