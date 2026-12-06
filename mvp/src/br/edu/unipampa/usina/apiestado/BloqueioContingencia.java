package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.apiestado.http.Requisicao;

import java.io.IOException;

/**
 * RF10 / #99: com protocolo de contingência ativo as operações de rotina (cenários, anomalia de
 * demonstração, ligar o tempo real) ficam travadas — 423 Locked, dizendo qual protocolo trava.
 * Consultas (GET) e o tratamento de alarmes continuam liberados.
 */
final class BloqueioContingencia {
    private final EstadoAgregador estado;

    BloqueioContingencia(EstadoAgregador estado) {
        this.estado = estado;
    }

    /** Responde 423 e devolve {@code true} se há contingência ativa; senão não faz nada. */
    boolean bloqueou(Requisicao requisicao) throws IOException {
        if (!estado.isContingenciaAtiva()) {
            return false;
        }
        responder(requisicao);
        return true;
    }

    void responder(Requisicao requisicao) throws IOException {
        String motivo = estado.contingenciasAtivas().stream()
            .map(c -> c.nome() + " (emergencia #" + c.emergenciaId() + ", ativado por " + c.ativadoPor() + ")")
            .reduce((a, b) -> a + "; " + b)
            .orElse("protocolo de contingencia");
        requisicao.responderJson(423, "{\"erro\":\"protocolo de contingencia ativo\",\"bloqueadoPor\":"
            + Json.texto(motivo) + "}");
    }
}
