package br.edu.unipampa.usina.app.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;

import static br.edu.unipampa.usina.app.ui.ComponentesScada.CenterRenderer;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.EventTypeBadgeRenderer;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.IntegrityBadgeRenderer;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.ModernButton;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.OriginBadgeRenderer;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.RoundedPanel;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_AMBER;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_CRIMSON;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_CYAN;
import static br.edu.unipampa.usina.app.ui.EstiloScada.ACCENT_EMERALD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_CARD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_CARD_LIGHT;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BORDER_SUBTLE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.FONT_TABLE;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_MUTED;
import static br.edu.unipampa.usina.app.ui.EstiloScada.TEXT_PRIMARY;
import static br.edu.unipampa.usina.app.ui.EstiloScada.metricLabel;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.IconType;

/**
 * Coluna de eventos da Central: os 4 KPIs (medições, alarmes críticos, eventos auditados,
 * integridade SHA-256), a linha do tempo de eventos de domínio (EDA/pub-sub) e o painel de
 * gestão de alarmes (UC01/RF-2), com os botões de reconhecer/resolver.
 */
public final class PainelEventosAlarmes extends JPanel {
    private final DefaultTableModel modeloEventos = new DefaultTableModel(
        new Object[] {"Hora", "Evento", "Origem", "Detalhes", "Integridade"}, 0
    ) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable tabelaEventos = new JTable(modeloEventos);
    private final JTextArea areaAlarmes = new JTextArea();

    private final JLabel totalMedicoes = metricLabel("0", ACCENT_CYAN);
    private final JLabel totalAlarmes = metricLabel("0", ACCENT_CRIMSON);
    private final JLabel totalAuditoria = metricLabel("0", ACCENT_AMBER);
    private final JLabel integridade = metricLabel("OK", ACCENT_EMERALD);

    public PainelEventosAlarmes(Runnable aoReconhecer, Runnable aoResolver) {
        setOpaque(false);
        setLayout(new BorderLayout(0, 10));

        add(painelKpis(), BorderLayout.NORTH);
        add(painelEventos(), BorderLayout.CENTER);
        add(painelAlarmes(aoReconhecer, aoResolver), BorderLayout.SOUTH);
    }

    private JPanel painelKpis() {
        JPanel painel = new JPanel(new GridLayout(1, 4, 10, 0));
        painel.setOpaque(false);
        painel.add(kpiCard("MEDIÇÕES", totalMedicoes, ACCENT_CYAN));
        painel.add(kpiCard("ALARMES CRÍTICOS", totalAlarmes, ACCENT_CRIMSON));
        painel.add(kpiCard("EVENTOS AUDITADOS", totalAuditoria, ACCENT_AMBER));
        painel.add(kpiCard("INTEGRIDADE SHA-256", integridade, ACCENT_EMERALD));
        return painel;
    }

    private JPanel kpiCard(String nome, JLabel valor, Color acento) {
        RoundedPanel card = new RoundedPanel(12, BG_CARD, BORDER_SUBTLE);
        card.setLayout(new BorderLayout());
        card.setBorder(new EmptyBorder(10, 14, 10, 14));

        JLabel titulo = new JLabel(nome);
        titulo.setForeground(TEXT_MUTED);
        titulo.setFont(new Font("Segoe UI", Font.BOLD, 10));

        valor.setForeground(acento);

        card.add(titulo, BorderLayout.NORTH);
        card.add(valor, BorderLayout.CENTER);
        return card;
    }

    private RoundedPanel painelEventos() {
        tabelaEventos.setBackground(BG_CARD);
        tabelaEventos.setForeground(TEXT_PRIMARY);
        tabelaEventos.setGridColor(new Color(25, 36, 58));
        tabelaEventos.setShowVerticalLines(false);
        tabelaEventos.setIntercellSpacing(new Dimension(0, 1));
        tabelaEventos.setSelectionBackground(new Color(30, 58, 138));
        tabelaEventos.setSelectionForeground(TEXT_PRIMARY);
        tabelaEventos.setRowHeight(30);
        tabelaEventos.setFont(FONT_TABLE);
        tabelaEventos.getTableHeader().setBackground(BG_CARD_LIGHT);
        tabelaEventos.getTableHeader().setForeground(TEXT_PRIMARY);
        tabelaEventos.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        tabelaEventos.getTableHeader().setPreferredSize(new Dimension(0, 32));
        tabelaEventos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        tabelaEventos.getColumnModel().getColumn(0).setPreferredWidth(68);
        tabelaEventos.getColumnModel().getColumn(1).setPreferredWidth(145);
        tabelaEventos.getColumnModel().getColumn(2).setPreferredWidth(95);
        tabelaEventos.getColumnModel().getColumn(3).setPreferredWidth(420);
        tabelaEventos.getColumnModel().getColumn(4).setPreferredWidth(85);

        tabelaEventos.getColumnModel().getColumn(0).setCellRenderer(new CenterRenderer());
        tabelaEventos.getColumnModel().getColumn(1).setCellRenderer(new EventTypeBadgeRenderer());
        tabelaEventos.getColumnModel().getColumn(2).setCellRenderer(new OriginBadgeRenderer());
        tabelaEventos.getColumnModel().getColumn(4).setCellRenderer(new IntegrityBadgeRenderer());

        JScrollPane scroll = new JScrollPane(tabelaEventos);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_SUBTLE));
        scroll.getViewport().setBackground(BG_CARD);

        RoundedPanel painelEventos = new RoundedPanel(12, BG_CARD, BORDER_SUBTLE);
        painelEventos.setLayout(new BorderLayout(0, 8));
        painelEventos.setBorder(new EmptyBorder(10, 12, 10, 12));

        JLabel lblEventos = new JLabel("LINHA DO TEMPO DE EVENTOS DE DOMÍNIO (EDA / PUB-SUB)");
        lblEventos.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblEventos.setForeground(TEXT_MUTED);

        painelEventos.add(lblEventos, BorderLayout.NORTH);
        painelEventos.add(scroll, BorderLayout.CENTER);
        return painelEventos;
    }

    private RoundedPanel painelAlarmes(Runnable aoReconhecer, Runnable aoResolver) {
        areaAlarmes.setEditable(false);
        areaAlarmes.setRows(4);
        areaAlarmes.setLineWrap(true);
        areaAlarmes.setWrapStyleWord(true);
        areaAlarmes.setBackground(new Color(24, 15, 20));
        areaAlarmes.setForeground(new Color(254, 205, 211));
        areaAlarmes.setCaretColor(TEXT_PRIMARY);
        areaAlarmes.setFont(new Font("Consolas", Font.PLAIN, 12));
        areaAlarmes.setText("Nenhum alarme pendente nesta sessão.\n");

        JScrollPane alarmScroll = new JScrollPane(areaAlarmes);
        alarmScroll.setBorder(BorderFactory.createLineBorder(new Color(159, 18, 57, 120)));
        alarmScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);

        RoundedPanel painelAlarmes = new RoundedPanel(12, BG_CARD, BORDER_SUBTLE);
        painelAlarmes.setLayout(new BorderLayout(0, 8));
        painelAlarmes.setBorder(new EmptyBorder(10, 12, 10, 12));

        JPanel topoAlarme = new JPanel(new BorderLayout());
        topoAlarme.setOpaque(false);
        JLabel lblAlarme = new JLabel("GESTÃO DE ALARMES & NOTIFICAÇÕES (UC01 / RF-2)");
        lblAlarme.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblAlarme.setForeground(TEXT_MUTED);

        JPanel acoesAlarmes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        acoesAlarmes.setOpaque(false);

        ModernButton btnReconhecer = new ModernButton("Validar / Reconhecer", IconType.CHECK, new Color(180, 83, 9), new Color(217, 119, 6));
        btnReconhecer.addActionListener(e -> aoReconhecer.run());

        ModernButton btnResolver = new ModernButton("Normalizar / Encerrar", IconType.REFRESH, new Color(5, 150, 105), new Color(16, 185, 129));
        btnResolver.addActionListener(e -> aoResolver.run());

        acoesAlarmes.add(btnReconhecer);
        acoesAlarmes.add(btnResolver);

        topoAlarme.add(lblAlarme, BorderLayout.WEST);
        topoAlarme.add(acoesAlarmes, BorderLayout.EAST);

        painelAlarmes.add(topoAlarme, BorderLayout.NORTH);
        painelAlarmes.add(alarmScroll, BorderLayout.CENTER);
        return painelAlarmes;
    }

    public void adicionarEvento(String hora, String tipo, String origem, String detalhes, boolean integra) {
        modeloEventos.addRow(new Object[] {hora, tipo, origem, detalhes, integra ? "OK" : "FALHA"});
        int ultima = modeloEventos.getRowCount() - 1;
        tabelaEventos.scrollRectToVisible(tabelaEventos.getCellRect(ultima, 0, true));
    }

    public void registrarMensagemAlarme(String texto) {
        if (areaAlarmes.getText().startsWith("Nenhum")) {
            areaAlarmes.setText("");
        }
        areaAlarmes.append(texto);
    }

    public void atualizarMetricas(ControladorCentral.Metricas m) {
        totalMedicoes.setText(Integer.toString(m.totalMedicoes()));
        totalAlarmes.setText(Integer.toString(m.totalAlarmes()));
        totalAuditoria.setText(Integer.toString(m.totalAuditoria()));
        integridade.setText(m.integridadeOk() ? "OK" : "FALHA");
        integridade.setForeground(m.integridadeOk() ? ACCENT_EMERALD : ACCENT_CRIMSON);
    }
}
