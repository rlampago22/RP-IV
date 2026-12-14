package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;

/** Serialização da resposta de {@code GET /api/auditoria/integridade}. */
final class AuditoriaJson {
    private AuditoriaJson() {}

    static String integridade(boolean integra, int entradas, String ultimoHash) {
        return "{\"integra\":" + integra
            + ",\"entradas\":" + entradas
            + ",\"ultimoHash\":" + Json.texto(ultimoHash) + "}";
    }
}
