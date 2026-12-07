package br.edu.unipampa.usina.app.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_AMBER;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_CRIMSON;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_EMERALD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_CARD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BORDER_SUBTLE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.FONT_BADGE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_DIM;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_MUTED;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_PRIMARY;

/**
 * Componentes gráficos customizados do design system SCADA (cantos arredondados, barras de
 * telemetria, o HUD do núcleo, botões e ícones vetoriais, badges de tabela) — extraídos de
 * {@code SistemaMvpUI} para serem reusados pelos painéis sem acoplar um painel ao outro.
 */
public final class ComponentesScada {
    private ComponentesScada() {}

    /** Painel com cantos arredondados e borda sutil antialiasada. */
    public static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color bg;
        private final Color border;

        public RoundedPanel(int radius, Color bg, Color border) {
            this.radius = radius;
            this.bg = bg;
            this.border = border;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(bg);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            if (border != null) {
                g2.setColor(border);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Barra gráfica de telemetria SCADA com preenchimento proporcional. */
    public static class SensorLevelBar extends JComponent {
        private final double min;
        private final double max;
        private final double atencao;
        private final Color corPadrao;
        private double valor;

        public SensorLevelBar(double min, double max, double atencao, String unidade, Color corPadrao) {
            this.min = min;
            this.max = max;
            this.atencao = atencao;
            this.corPadrao = corPadrao;
            setPreferredSize(new Dimension(100, 16));
            setMinimumSize(new Dimension(100, 16));
        }

        public void setValor(double v) {
            this.valor = v;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();

            g2.setColor(new Color(15, 23, 42));
            g2.fillRoundRect(0, 3, w, h - 6, 6, 6);
            g2.setColor(BORDER_SUBTLE);
            g2.drawRoundRect(0, 3, w - 1, h - 7, 6, 6);

            double ratio = Math.max(0.0, Math.min(1.0, (valor - min) / (max - min)));
            int fillW = (int) Math.round(ratio * (w - 2));

            Color corBarra = corPadrao;
            if (valor > max || valor < min) {
                corBarra = ACCENT_CRIMSON;
            } else if (valor > atencao) {
                corBarra = ACCENT_AMBER;
            }

            g2.setColor(corBarra);
            if (fillW > 0) {
                g2.fillRoundRect(1, 4, fillW, h - 8, 4, 4);
            }

            g2.dispose();
        }
    }

    /** Visualizador gráfico HUD do núcleo do reator nuclear (R-01). */
    public static final class ReactorCoreHUD extends JPanel {
        private boolean critico;
        private double anguloRotacao = 0;

        public ReactorCoreHUD() {
            setOpaque(true);
            setBackground(BG_CARD);
            setBorder(BorderFactory.createLineBorder(BORDER_SUBTLE, 1));
            setPreferredSize(new Dimension(360, 170));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 170));

            javax.swing.Timer animTimer = new javax.swing.Timer(50, e -> {
                anguloRotacao = (anguloRotacao + 1.5) % 360.0;
                repaint();
            });
            animTimer.start();
        }

        public void setCritico(boolean critico) {
            this.critico = critico;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int cx = 68;
            int cy = getHeight() / 2;
            Color cor = critico ? ACCENT_CRIMSON : ACCENT_EMERALD;

            g.setColor(new Color(cor.getRed(), cor.getGreen(), cor.getBlue(), critico ? 50 : 25));
            g.fillOval(cx - 52, cy - 52, 104, 104);

            g.setStroke(new BasicStroke(1.5f));
            g.setColor(new Color(cor.getRed(), cor.getGreen(), cor.getBlue(), 120));
            g.drawOval(cx - 44, cy - 44, 88, 88);

            g.setStroke(new BasicStroke(1.0f));
            g.setColor(BORDER_SUBTLE);
            g.drawOval(cx - 34, cy - 34, 68, 68);

            g.setColor(cor);
            g.setStroke(new BasicStroke(3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawArc(cx - 44, cy - 44, 88, 88, (int) anguloRotacao, 70);
            g.drawArc(cx - 44, cy - 44, 88, 88, (int) anguloRotacao + 180, 70);

            g.setColor(TEXT_PRIMARY);
            for (int i = 0; i < 4; i++) {
                double rad = Math.toRadians(i * 90 + 45);
                int px = cx + (int) (22 * Math.cos(rad));
                int py = cy + (int) (22 * Math.sin(rad));
                g.fillOval(px - 3, py - 3, 6, 6);
            }

            g.setFont(new Font("Consolas", Font.BOLD, 15));
            g.setColor(TEXT_PRIMARY);
            g.drawString("R-01", cx - 18, cy + 5);

            int tx = 132;
            g.setFont(new Font("Segoe UI", Font.BOLD, 13));
            g.setColor(TEXT_PRIMARY);
            g.drawString("NÚCLEO DO REATOR", tx, 38);

            g.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            g.setColor(TEXT_MUTED);
            g.drawString("Vaso PWR • 4 Loops Térmicos", tx, 56);

            g.setFont(new Font("Segoe UI", Font.BOLD, 12));
            g.setColor(cor);
            g.drawString(critico ? "● ALERTA GERAL / CRÍTICO" : "● OPERAÇÃO NOMINAL", tx, 82);

            g.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            g.setColor(TEXT_DIM);
            g.drawString("Potência: 3.411 MWth", tx, 106);
            g.drawString("Barras de Controle: 100%", tx, 124);

            g.dispose();
        }
    }

    public enum IconType {
        NONE, PLAY, PAUSE, WARNING, BOLT, CHECK, REFRESH, FOLDER
    }

    /** Ícones vetoriais desenhados via Java2D garantindo 100% de compatibilidade sem dependência de fontes Unicode. */
    public static final class VectorIcon implements javax.swing.Icon {
        private final IconType type;
        private final int width = 14;
        private final int height = 14;

        public VectorIcon(IconType type) {
            this.type = type;
        }

        @Override
        public int getIconWidth() {
            return type == IconType.NONE ? 0 : width;
        }

        @Override
        public int getIconHeight() {
            return type == IconType.NONE ? 0 : height;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            if (type == IconType.NONE) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

            int cx = x;
            int cy = y;

            switch (type) {
                case PLAY -> {
                    g2.setColor(Color.WHITE);
                    int[] px = {cx + 2, cx + 12, cx + 2};
                    int[] py = {cy + 1, cy + 7, cy + 13};
                    g2.fillPolygon(px, py, 3);
                }
                case PAUSE -> {
                    g2.setColor(Color.WHITE);
                    g2.fillRect(cx + 2, cy + 2, 3, 10);
                    g2.fillRect(cx + 8, cy + 2, 3, 10);
                }
                case WARNING -> {
                    int[] px = {cx + 7, cx + 14, cx};
                    int[] py = {cy + 1, cy + 13, cy + 13};
                    g2.setColor(new Color(254, 240, 138));
                    g2.fillPolygon(px, py, 3);
                    g2.setColor(new Color(153, 27, 27));
                    g2.fillRect(cx + 6, cy + 5, 2, 4);
                    g2.fillRect(cx + 6, cy + 10, 2, 2);
                }
                case BOLT -> {
                    int[] px = {cx + 8, cx + 3, cx + 8, cx + 5, cx + 13, cx + 7};
                    int[] py = {cy + 1, cy + 7, cy + 7, cy + 13, cy + 6, cy + 6};
                    g2.setColor(new Color(253, 224, 71));
                    g2.fillPolygon(px, py, 6);
                }
                case CHECK -> {
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawLine(cx + 2, cy + 7, cx + 5, cy + 11);
                    g2.drawLine(cx + 5, cy + 11, cx + 12, cy + 3);
                }
                case REFRESH -> {
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawArc(cx + 1, cy + 2, 10, 10, 50, 270);
                    int[] px = {cx + 7, cx + 12, cx + 8};
                    int[] py = {cy + 1, cy + 3, cy + 6};
                    g2.fillPolygon(px, py, 3);
                }
                case FOLDER -> {
                    g2.setColor(new Color(253, 224, 71));
                    g2.fillRect(cx + 1, cy + 2, 5, 2);
                    g2.fillRect(cx + 1, cy + 4, 12, 7);
                    g2.setColor(new Color(202, 138, 4));
                    g2.drawRect(cx + 1, cy + 4, 11, 6);
                }
                default -> {}
            }
            g2.dispose();
        }
    }

    /** Botão moderno com cantos arredondados, ícones vetoriais nativos e efeito hover. */
    public static class ModernButton extends javax.swing.JButton {
        private final Color baseColor;
        private final Color hoverColor;
        private boolean hover = false;

        public ModernButton(String texto, IconType iconType, Color baseColor, Color hoverColor) {
            super(texto);
            this.baseColor = baseColor;
            this.hoverColor = hoverColor;
            if (iconType != null && iconType != IconType.NONE) {
                setIcon(new VectorIcon(iconType));
                setIconTextGap(7);
            }
            setFont(new Font("Segoe UI", Font.BOLD, 11));
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setCursor(new Cursor(Cursor.HAND_CURSOR));
            setBorder(new EmptyBorder(8, 14, 8, 14));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
        }

        public void setIconType(IconType iconType) {
            if (iconType != null && iconType != IconType.NONE) {
                setIcon(new VectorIcon(iconType));
                setIconTextGap(7);
            } else {
                setIcon(null);
            }
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(hover ? hoverColor : baseColor);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =========================================================================
    // RENDERIZADORES DE TABELA (BADGES COLORIDOS)
    // =========================================================================

    public static class CenterRenderer extends DefaultTableCellRenderer {
        public CenterRenderer() {
            setHorizontalAlignment(SwingConstants.CENTER);
            setFont(new Font("Consolas", Font.PLAIN, 12));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            c.setForeground(TEXT_MUTED);
            c.setBackground(row % 2 == 0 ? BG_CARD : new Color(15, 23, 42));
            return c;
        }
    }

    public static class EventTypeBadgeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            String str = value != null ? value.toString() : "";
            lbl.setFont(FONT_BADGE);
            lbl.setHorizontalAlignment(SwingConstants.CENTER);

            Color badgeBg = new Color(30, 41, 59);
            Color badgeFg = TEXT_PRIMARY;

            if (str.contains("MEDICAO")) {
                badgeBg = new Color(8, 51, 68);
                badgeFg = new Color(56, 189, 248);
            } else if (str.contains("ALARME_EMITIDO")) {
                badgeBg = new Color(127, 29, 29);
                badgeFg = new Color(254, 202, 202);
            } else if (str.contains("OBSERVACAO")) {
                badgeBg = new Color(120, 53, 15);
                badgeFg = new Color(253, 230, 138);
            } else if (str.contains("FALHA")) {
                badgeBg = new Color(88, 28, 135);
                badgeFg = new Color(233, 213, 255);
            } else if (str.contains("RECONHECIDO")) {
                badgeBg = new Color(154, 52, 18);
                badgeFg = new Color(254, 215, 170);
            } else if (str.contains("RESOLVIDO")) {
                badgeBg = new Color(6, 78, 59);
                badgeFg = new Color(167, 243, 208);
            }

            lbl.setOpaque(true);
            lbl.setBackground(badgeBg);
            lbl.setForeground(badgeFg);
            return lbl;
        }
    }

    public static class OriginBadgeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            lbl.setFont(new Font("Consolas", Font.BOLD, 11));
            lbl.setHorizontalAlignment(SwingConstants.CENTER);
            lbl.setOpaque(true);
            lbl.setBackground(row % 2 == 0 ? BG_CARD : new Color(15, 23, 42));
            lbl.setForeground(TEXT_PRIMARY);
            return lbl;
        }
    }

    public static class IntegrityBadgeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            String str = value != null ? value.toString() : "";
            lbl.setFont(FONT_BADGE);
            lbl.setHorizontalAlignment(SwingConstants.CENTER);
            lbl.setOpaque(true);

            if ("OK".equalsIgnoreCase(str)) {
                lbl.setBackground(new Color(6, 78, 59));
                lbl.setForeground(new Color(167, 243, 208));
            } else {
                lbl.setBackground(new Color(127, 29, 29));
                lbl.setForeground(new Color(254, 202, 202));
            }
            return lbl;
        }
    }
}
