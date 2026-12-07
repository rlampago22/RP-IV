package br.edu.unipampa.usina.alarmes;

import br.edu.unipampa.usina.infraestruturaeventos.MedicaoRegistrada;
import java.util.Optional;

public final class AvaliadorFaixaSegura implements AvaliadorLimiar {
    @Override
    public boolean foraDaFaixaSegura(MedicaoRegistrada medicao) {
        return medicao.valor() < medicao.limiteMinimo()
            || medicao.valor() > medicao.limiteMaximo();
    }

    @Override
    public Optional<SeveridadeAlarme> avaliar(MedicaoRegistrada medicao) {
        if (foraDaFaixaSegura(medicao)) {
            return Optional.of(SeveridadeAlarme.CRITICA);
        }
        boolean foraDaFaixaDeAtencao = medicao.valor() < medicao.atencaoMinima()
            || medicao.valor() > medicao.atencaoMaxima();
        return foraDaFaixaDeAtencao
            ? Optional.of(SeveridadeAlarme.ATENCAO)
            : Optional.empty();
    }
}
