package br.edu.unipampa.usina.alarmes;

import br.edu.unipampa.usina.infraestruturaeventos.MedicaoRegistrada;
import java.util.Optional;

/** Strategy que classifica medições conforme os limiares da configuração recebida. */
@FunctionalInterface
public interface AvaliadorLimiar {
    boolean foraDaFaixaSegura(MedicaoRegistrada medicao);

    /**
     * Classifica um alarme quando a estratégia conhece mais de um nível de limiar.
     * Implementações antigas que só verificam a faixa segura continuam indicando
     * uma violação como crítica.
     */
    default Optional<SeveridadeAlarme> avaliar(MedicaoRegistrada medicao) {
        return foraDaFaixaSegura(medicao)
            ? Optional.of(SeveridadeAlarme.CRITICA)
            : Optional.empty();
    }
}
