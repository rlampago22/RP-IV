package br.edu.unipampa.usina.infraestruturaeventos;

import java.time.Instant;
import java.util.Locale;

public record MedicaoRegistrada(
    String reatorId,
    Instant ocorridoEm,
    long sensorId,
    String tipoSensor,
    String unidade,
    double valor,
    double limiteMinimo,
    double limiteMaximo,
    double atencaoMinima,
    double atencaoMaxima
) implements EventoDominio {

    public MedicaoRegistrada {
        reatorId = EventoDominio.reatorOuPrincipal(reatorId);
    }

    /** Medição do reator principal — forma usada antes de o sistema ter 5 reatores. */
    public MedicaoRegistrada(
        String reatorId,
        Instant ocorridoEm,
        long sensorId,
        String tipoSensor,
        String unidade,
        double valor,
        double limiteMinimo,
        double limiteMaximo
    ) {
        this(
            reatorId,
            ocorridoEm,
            sensorId,
            tipoSensor,
            unidade,
            valor,
            limiteMinimo,
            limiteMaximo,
            limiteMinimo,
            limiteMaximo
        );
    }

    /** Medição do reator principal com as faixas segura e de atenção. */
    public MedicaoRegistrada(
        Instant ocorridoEm,
        long sensorId,
        String tipoSensor,
        String unidade,
        double valor,
        double limiteMinimo,
        double limiteMaximo,
        double atencaoMinima,
        double atencaoMaxima
    ) {
        this(
            REATOR_PRINCIPAL,
            ocorridoEm,
            sensorId,
            tipoSensor,
            unidade,
            valor,
            limiteMinimo,
            limiteMaximo,
            atencaoMinima,
            atencaoMaxima
        );
    }

    public MedicaoRegistrada(
        Instant ocorridoEm,
        long sensorId,
        String tipoSensor,
        String unidade,
        double valor,
        double limiteMinimo,
        double limiteMaximo
    ) {
        this(
            REATOR_PRINCIPAL,
            ocorridoEm,
            sensorId,
            tipoSensor,
            unidade,
            valor,
            limiteMinimo,
            limiteMaximo,
            limiteMinimo,
            limiteMaximo
        );
    }

    @Override
    public String tipo() {
        return "MEDICAO_REGISTRADA";
    }

    @Override
    public String resumo() {
        return String.format(
            Locale.ROOT,
            "reator=%s sensor=%d tipo=%s valor=%.2f %s faixa=[%.2f, %.2f] atencao=[%.2f, %.2f]",
            reatorId,
            sensorId,
            tipoSensor,
            valor,
            unidade,
            limiteMinimo,
            limiteMaximo,
            atencaoMinima,
            atencaoMaxima
        );
    }
}
