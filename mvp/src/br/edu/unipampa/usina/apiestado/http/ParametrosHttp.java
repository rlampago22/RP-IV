package br.edu.unipampa.usina.apiestado.http;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Leitura de query string e de campos do corpo JSON, sem nenhuma regra de domínio. */
public final class ParametrosHttp {
    private ParametrosHttp() {}

    /** Pares {@code chave=valor} decodificados; valores em branco são ignorados. */
    public static Map<String, String> daQuery(String queryCrua) {
        Map<String, String> parametros = new HashMap<>();
        if (queryCrua == null || queryCrua.isBlank()) {
            return parametros;
        }
        for (String par : queryCrua.split("&")) {
            int igual = par.indexOf('=');
            if (igual <= 0) {
                continue;
            }
            String chave = URLDecoder.decode(par.substring(0, igual), StandardCharsets.UTF_8);
            String valor = URLDecoder.decode(par.substring(igual + 1), StandardCharsets.UTF_8);
            if (!valor.isBlank()) {
                parametros.put(chave, valor);
            }
        }
        return parametros;
    }

    /**
     * Valor texto de {@code "campo": "..."} no JSON (leitura simples, sem dependência externa);
     * {@code padrao} se o corpo, o campo ou o valor estiver vazio.
     */
    public static String campoJson(String json, String campo, String padrao) {
        if (json == null || json.isBlank()) {
            return padrao;
        }
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(campo) + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher matcher = pattern.matcher(json);
        if (matcher.find()) {
            String valor = matcher.group(1).trim();
            return valor.isEmpty() ? padrao : valor;
        }
        return padrao;
    }
}
