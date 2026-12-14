package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.apiestado.http.Json;
import br.edu.unipampa.usina.segurancaacesso.RegistroAcesso;

import java.util.List;

/** Serialização dos registros de acesso (RF08). */
final class AcessoJson {
    private AcessoJson() {}

    static String registro(RegistroAcesso registro) {
        return "{"
            + "\"id\":" + Json.texto(registro.getId()) + ","
            + "\"credencial\":" + Json.texto(registro.getCredencial()) + ","
            + "\"area\":" + Json.texto(registro.getArea()) + ","
            + "\"resultado\":" + Json.texto(registro.getResultado()) + ","
            + "\"ocorridoEm\":\"" + registro.getOcorridoEm() + "\""
            + "}";
    }

    static String lista(List<RegistroAcesso> registros) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < registros.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(registro(registros.get(i)));
        }
        return sb.append(']').toString();
    }
}
