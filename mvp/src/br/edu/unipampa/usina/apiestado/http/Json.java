package br.edu.unipampa.usina.apiestado.http;

/** Utilitário mínimo de serialização JSON (Zero External Dependencies). */
public final class Json {
    private Json() {}

    /** Texto JSON entre aspas, com {@code \} e {@code "} escapados; {@code null} vira {@code ""}. */
    public static String texto(String valor) {
        return "\"" + escapar(valor) + "\"";
    }

    public static String escapar(String valor) {
        return valor == null ? "" : valor.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** {@code {"erro":"..."}} com a mensagem escapada. */
    public static String erro(String mensagem) {
        return "{\"erro\":" + texto(mensagem) + "}";
    }
}
