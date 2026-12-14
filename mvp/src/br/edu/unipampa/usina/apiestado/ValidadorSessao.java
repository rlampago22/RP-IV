package br.edu.unipampa.usina.apiestado;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Issue #115 — confirma na Central (Spring, 8081) quem é o dono de uma sessão, para o núcleo poder
 * gravar o operador de serviço como {@code SESSAO_VALIDADA} em vez de aceitar um nome declarado.
 *
 * <p>O navegador manda ao núcleo o mesmo cookie de sessão da Central (cookie vale por host, não por
 * porta: {@code localhost:8080} e {@code localhost:8081} recebem o mesmo). O núcleo repassa esse
 * cookie para {@code GET /api/auth/me}: se a Central responder 200, a sessão é real e o nome vem
 * dela — não do corpo da requisição. Um {@code curl} sem sessão válida leva 401.
 */
public interface ValidadorSessao {
    record Sessao(String nome, String email, List<String> papeis) { }

    /**
     * Sessão dona do cookie, ou vazio se a Central recusar (401/403).
     *
     * @throws IOException se a Central não puder ser consultada — "não sei" não é "sessão inválida"
     */
    Optional<Sessao> validar(String cookie) throws IOException;

    /** Consulta real à Central. {@code base} como {@code http://localhost:8081}. */
    static ValidadorSessao http(String base) {
        return new Http(URI.create(base.replaceAll("/+$", "") + "/api/auth/me"));
    }

    /** Base da Central: {@code -Dusina.central.url} ou {@code USINA_CENTRAL_URL}, padrão 8081 local. */
    static String basePadrao() {
        String propriedade = System.getProperty("usina.central.url");
        if (propriedade != null && !propriedade.isBlank()) return propriedade;
        String ambiente = System.getenv("USINA_CENTRAL_URL");
        return ambiente != null && !ambiente.isBlank() ? ambiente : "http://localhost:8081";
    }

    final class Http implements ValidadorSessao {
        private static final Pattern NOME = Pattern.compile("\"nome\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        private static final Pattern EMAIL = Pattern.compile("\"email\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        private static final Pattern PAPEIS = Pattern.compile("\"papeis\"\\s*:\\s*\\[([^\\]]*)]");
        private static final Pattern TEXTO = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

        private final URI me;
        private final HttpClient cliente = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

        Http(URI me) {
            this.me = me;
        }

        @Override
        public Optional<Sessao> validar(String cookie) throws IOException {
            if (cookie == null || cookie.isBlank()) {
                return Optional.empty();
            }
            HttpRequest requisicao = HttpRequest.newBuilder(me)
                .timeout(Duration.ofSeconds(3))
                .header("Cookie", cookie)
                .GET()
                .build();
            HttpResponse<String> resposta;
            try {
                resposta = cliente.send(requisicao, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (InterruptedException interrompido) {
                Thread.currentThread().interrupt();
                throw new IOException("consulta interrompida", interrompido);
            }
            if (resposta.statusCode() == 401 || resposta.statusCode() == 403) {
                return Optional.empty();
            }
            if (resposta.statusCode() != 200) {
                throw new IOException("Central respondeu " + resposta.statusCode() + " em " + me);
            }
            return Optional.of(ler(resposta.body()));
        }

        static Sessao ler(String json) throws IOException {
            Matcher nome = NOME.matcher(json);
            if (!nome.find()) {
                throw new IOException("resposta da Central sem nome");
            }
            Matcher email = EMAIL.matcher(json);
            List<String> papeis = new ArrayList<>();
            Matcher lista = PAPEIS.matcher(json);
            if (lista.find()) {
                Matcher papel = TEXTO.matcher(lista.group(1));
                while (papel.find()) {
                    papeis.add(desescapar(papel.group(1)));
                }
            }
            return new Sessao(desescapar(nome.group(1)), email.find() ? desescapar(email.group(1)) : "", List.copyOf(papeis));
        }

        private static String desescapar(String valor) {
            StringBuilder saida = new StringBuilder(valor.length());
            for (int i = 0; i < valor.length(); i++) {
                char c = valor.charAt(i);
                if (c != '\\' || i + 1 >= valor.length()) {
                    saida.append(c);
                    continue;
                }
                char proximo = valor.charAt(++i);
                switch (proximo) {
                    case 'n' -> saida.append('\n');
                    case 't' -> saida.append('\t');
                    case 'r' -> saida.append('\r');
                    case 'u' -> {
                        saida.append((char) Integer.parseInt(valor.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                    default -> saida.append(proximo);
                }
            }
            return saida.toString();
        }
    }
}
