package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.historicooperacional.FiltroHistorico;
import br.edu.unipampa.usina.historicooperacional.RegistroHistorico;

import java.time.Instant;
import java.util.Map;

/**
 * Converte a query string das rotas de histórico (RF16/RF17) em {@link FiltroHistorico}.
 * Valor mal formado vira {@link FiltroHistorico.FiltroInvalidoException}, que a rota responde com 400.
 */
final class ParametrosHistorico {
    private ParametrosHistorico() {}

    static FiltroHistorico filtro(Map<String, String> p) {
        return new FiltroHistorico(
            instante(p.get("de"), "de"),
            instante(p.get("ate"), "ate"),
            new FiltroHistorico.Faixa(decimal(p.get("temperaturaMin"), "temperaturaMin"),
                decimal(p.get("temperaturaMax"), "temperaturaMax")),
            new FiltroHistorico.Faixa(decimal(p.get("pressaoMin"), "pressaoMin"),
                decimal(p.get("pressaoMax"), "pressaoMax")),
            new FiltroHistorico.Faixa(decimal(p.get("radiacaoMin"), "radiacaoMin"),
                decimal(p.get("radiacaoMax"), "radiacaoMax")),
            new FiltroHistorico.Faixa(decimal(p.get("fluxoMin"), "fluxoMin"),
                decimal(p.get("fluxoMax"), "fluxoMax")),
            p.get("operador"),
            p.get("reator")
        );
    }

    static int limite(Map<String, String> p) {
        String valor = p.get("limite");
        if (valor == null) {
            return RegistroHistorico.LIMITE_PADRAO;
        }
        try {
            return Integer.parseInt(valor);
        } catch (NumberFormatException invalido) {
            throw new FiltroHistorico.FiltroInvalidoException("Parametro limite deve ser inteiro.");
        }
    }

    private static Instant instante(String valor, String campo) {
        if (valor == null) {
            return null;
        }
        try {
            return Instant.parse(valor);
        } catch (RuntimeException invalido) {
            throw new FiltroHistorico.FiltroInvalidoException(
                "Parametro " + campo + " deve ser data ISO-8601 (ex.: 2026-10-05T12:00:00Z).");
        }
    }

    private static Double decimal(String valor, String campo) {
        if (valor == null) {
            return null;
        }
        try {
            return Double.parseDouble(valor);
        } catch (NumberFormatException invalido) {
            throw new FiltroHistorico.FiltroInvalidoException("Parametro " + campo + " deve ser numerico.");
        }
    }
}
