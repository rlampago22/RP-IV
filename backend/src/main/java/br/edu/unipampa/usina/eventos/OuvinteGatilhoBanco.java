package br.edu.unipampa.usina.eventos;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Ponta Java do trigger de banco (#108): {@code LISTEN usina_evento_critico} no Postgres.
 *
 * <p>Os triggers de {@code V9__trigger_push_critico.sql} chamam {@code pg_notify} quando é gravado
 * um alarme novo, uma falha de sensor ou uma mudança do protocolo de contingência. Este componente
 * mantém uma conexão escutando esse canal e entrega cada aviso ao {@link DisparoGatilhoBanco}, que
 * busca o snapshot no núcleo e distribui pelo {@link CanalSse}.
 *
 * <p>Só existe no perfil {@code postgres}: o H2 não tem {@code LISTEN/NOTIFY}. Lá o push continua
 * vindo do {@code EncaminhadorEventosSpring} do núcleo.
 *
 * <p>Os avisos são tratados numa thread à parte, em ordem, para o laço do {@code LISTEN} não ficar
 * parado enquanto a contingência espera o núcleo sincronizar. Se a conexão cair, o laço reabre e
 * volta a escutar; o que for notificado nesse intervalo se perde (o {@code pg_notify} não guarda
 * fila para quem não está escutando) — o polling de 2 s do front cobre essa janela.
 *
 * <p><b>Conexão própria, fora do pool:</b> a escuta abre a sua conexão com os mesmos dados do
 * datasource, em vez de pegar uma do Hikari. Com uma conexão do pool, quando ela morria o erro
 * saía pela API do driver ({@code getNotifications}), que o pool não enxerga: a conexão morta voltava
 * ao pool como boa e a próxima requisição comum (ex.: ativar protocolo) falhava com 500. Isso
 * apareceu no teste de reconexão da #108. De quebra, a escuta não ocupa uma vaga do pool.
 */
@Component
@Profile("postgres")
public class OuvinteGatilhoBanco implements SmartLifecycle {
    private static final Logger LOG = LoggerFactory.getLogger(OuvinteGatilhoBanco.class);

    public static final String CANAL = "usina_evento_critico";
    private static final int ESPERA_NOTIFICACAO_MS = 1_000;
    private static final Duration ESPERA_RECONEXAO = Duration.ofSeconds(2);
    private static final Duration TIMEOUT_NUCLEO = Duration.ofSeconds(2);

    private final DataSourceProperties banco;
    private final DisparoGatilhoBanco disparo;
    private final ExecutorService tratamento =
        Executors.newSingleThreadExecutor(r -> new Thread(r, "push-banco-disparo"));

    private volatile boolean rodando;
    private Thread escuta;

    public OuvinteGatilhoBanco(
        DataSourceProperties banco,
        CanalSse canal,
        ObjectMapper json,
        @Value("${app.nucleo-url:http://localhost:8080}") String nucleoUrl
    ) {
        this.banco = banco;
        this.disparo = new DisparoGatilhoBanco(canal, snapshotHttp(nucleoUrl, json), json);
    }

    @Override
    public void start() {
        rodando = true;
        escuta = new Thread(this::escutar, "push-banco-listen");
        escuta.setDaemon(true);
        escuta.start();
    }

    @Override
    public void stop() {
        rodando = false;
        if (escuta != null) {
            escuta.interrupt();
        }
        tratamento.shutdownNow();
    }

    @Override
    public boolean isRunning() {
        return rodando;
    }

    private void escutar() {
        while (rodando) {
            try (Connection conexao = DriverManager.getConnection(
                     banco.determineUrl(), banco.determineUsername(), banco.determinePassword())) {
                PGConnection pg = conexao.unwrap(PGConnection.class);
                try (Statement sql = conexao.createStatement()) {
                    sql.execute("LISTEN " + CANAL);
                }
                LOG.info("[PUSH/BANCO] Escutando o canal {} (trigger do Postgres, #108).", CANAL);
                while (rodando) {
                    PGNotification[] avisos = pg.getNotifications(ESPERA_NOTIFICACAO_MS);
                    if (avisos == null) {
                        continue;
                    }
                    for (PGNotification aviso : avisos) {
                        String payload = aviso.getParameter();
                        tratamento.execute(() -> disparo.tratar(payload));
                    }
                }
            } catch (SQLException falha) {
                if (!rodando) {
                    return;
                }
                LOG.warn("[PUSH/BANCO] Conexão do LISTEN caiu ({}); reabrindo em {} s.",
                    falha.getMessage(), ESPERA_RECONEXAO.toSeconds());
                try {
                    Thread.sleep(ESPERA_RECONEXAO.toMillis());
                } catch (InterruptedException interrompido) {
                    return;
                }
            }
        }
    }

    /** {@code GET <nucleo>/api/estado} — o mesmo snapshot que o front recebe no polling. */
    private static java.util.function.Supplier<Optional<JsonNode>> snapshotHttp(String nucleoUrl, ObjectMapper json) {
        HttpClient cliente = HttpClient.newBuilder().connectTimeout(TIMEOUT_NUCLEO).build();
        URI estado = URI.create(nucleoUrl.replaceAll("/+$", "") + "/api/estado");
        return () -> {
            try {
                HttpResponse<String> resposta = cliente.send(
                    HttpRequest.newBuilder(estado).timeout(TIMEOUT_NUCLEO).GET().build(),
                    HttpResponse.BodyHandlers.ofString()
                );
                if (resposta.statusCode() != 200) {
                    return Optional.empty();
                }
                return Optional.of(json.readTree(resposta.body()));
            } catch (InterruptedException interrompido) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            } catch (Exception indisponivel) {
                return Optional.empty();
            }
        };
    }
}
