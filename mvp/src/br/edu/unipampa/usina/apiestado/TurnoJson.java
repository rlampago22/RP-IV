package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.historicooperacional.OperadorDeServico;

import java.time.Instant;
import java.util.List;

/** Serialização de quem está de serviço ({@code /api/turno}). */
final class TurnoJson {
    private TurnoJson() {}

    static String escrever(OperadorDeServico operadorDeServico) {
        StringBuilder papeis = new StringBuilder("[");
        List<String> lista = operadorDeServico.papeis();
        for (int i = 0; i < lista.size(); i++) {
            if (i > 0) {
                papeis.append(',');
            }
            papeis.append(Json.texto(lista.get(i)));
        }
        papeis.append(']');
        Instant desde = operadorDeServico.identificadoEm();
        return "{\"operador\":" + Json.texto(operadorDeServico.nome())
            + ",\"papeis\":" + papeis
            + ",\"origem\":" + Json.texto(operadorDeServico.origem().name())
            + ",\"identificadoEm\":" + (desde == null ? "null" : Json.texto(desde.toString()))
            + "}";
    }
}
