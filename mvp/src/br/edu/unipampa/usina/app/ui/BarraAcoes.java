package br.edu.unipampa.usina.app.ui;

import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.event.ActionListener;

import static br.edu.unipampa.usina.app.ui.ComponentesScada.IconType;
import static br.edu.unipampa.usina.app.ui.ComponentesScada.ModernButton;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_CARD;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BG_CARD_LIGHT;
import static br.edu.unipampa.usina.app.ui.EstiloScada.BORDER_SUBTLE;

/**
 * Barra de ações inferior: botão de tempo real (toggle), os 4 cenários de demonstração
 * (normal, observação, anomalia, falha de sensor) e as ações de registrar leituras/abrir log.
 * Quem monta a tela ({@code SistemaMvpUI}) passa os callbacks — este painel só desenha os
 * botões e os aciona.
 */
public final class BarraAcoes extends ComponentesScada.RoundedPanel {
    private final ModernButton botaoTempoReal;

    public BarraAcoes(
        ActionListener aoAlternarTempoReal,
        ActionListener aoCenarioNormal,
        ActionListener aoCenarioObservacao,
        ActionListener aoCenarioAnomalia,
        ActionListener aoCenarioFalhaSensor,
        ActionListener aoRegistrarValores,
        ActionListener aoAbrirLog
    ) {
        super(14, BG_CARD, BORDER_SUBTLE);
        setLayout(new BorderLayout(10, 0));
        setBorder(new EmptyBorder(10, 14, 10, 14));

        javax.swing.JPanel ladoEsquerdo = new javax.swing.JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        ladoEsquerdo.setOpaque(false);

        botaoTempoReal = new ModernButton("Iniciar Tempo Real", IconType.PLAY, new Color(15, 118, 110), new Color(13, 148, 136));
        botaoTempoReal.addActionListener(aoAlternarTempoReal);

        ModernButton btnNormal = new ModernButton("Cenário Normal", IconType.NONE, new Color(13, 148, 136), new Color(20, 184, 166));
        btnNormal.addActionListener(aoCenarioNormal);

        ModernButton btnObservacao = new ModernButton("Observação (Alt. 1)", IconType.NONE, new Color(180, 83, 9), new Color(217, 119, 6));
        btnObservacao.addActionListener(aoCenarioObservacao);

        ModernButton btnAnomalia = new ModernButton("Simular Anomalia", IconType.WARNING, new Color(185, 28, 28), new Color(220, 38, 38));
        btnAnomalia.addActionListener(aoCenarioAnomalia);

        ModernButton btnFalha = new ModernButton("Falha Sensor (Exceção)", IconType.BOLT, new Color(109, 40, 217), new Color(124, 58, 237));
        btnFalha.addActionListener(aoCenarioFalhaSensor);

        ladoEsquerdo.add(botaoTempoReal);
        ladoEsquerdo.add(btnNormal);
        ladoEsquerdo.add(btnObservacao);
        ladoEsquerdo.add(btnAnomalia);
        ladoEsquerdo.add(btnFalha);

        javax.swing.JPanel ladoDireito = new javax.swing.JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        ladoDireito.setOpaque(false);

        ModernButton btnRegistrar = new ModernButton("Registrar Leituras", IconType.NONE, new Color(2, 132, 199), new Color(14, 165, 233));
        btnRegistrar.addActionListener(aoRegistrarValores);

        ModernButton btnLog = new ModernButton("Abrir Log", IconType.FOLDER, BG_CARD_LIGHT, BORDER_SUBTLE);
        btnLog.addActionListener(aoAbrirLog);

        ladoDireito.add(btnRegistrar);
        ladoDireito.add(btnLog);

        add(ladoEsquerdo, BorderLayout.CENTER);
        add(ladoDireito, BorderLayout.EAST);
    }

    public void atualizarBotaoTempoReal(boolean ativo) {
        if (ativo) {
            botaoTempoReal.setText("Pausar Tempo Real");
            botaoTempoReal.setIconType(IconType.PAUSE);
            botaoTempoReal.setBackground(new Color(220, 38, 38));
        } else {
            botaoTempoReal.setText("Iniciar Tempo Real");
            botaoTempoReal.setIconType(IconType.PLAY);
            botaoTempoReal.setBackground(new Color(15, 118, 110));
        }
    }
}
