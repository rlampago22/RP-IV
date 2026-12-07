package br.edu.unipampa.usina.contingencia;

import br.edu.unipampa.usina.persistencia.ConexaoBanco;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * No Postgres, o núcleo fica sabendo do protocolo de contingência pelo BANCO, na hora (issue #108):
 * {@code LISTEN usina_evento_critico}, o mesmo canal em que o trigger
 * {@code trg_push_protocolo_contingencia} (V9 do backend) avisa a ativação e o encerramento.
 *
 * <p>Substitui, só no Postgres, a consulta a cada 1 s do {@link SincronizadorContingencia#iniciar}.
 * Ao receber um aviso de protocolo, chama {@link SincronizadorContingencia#sincronizar()} uma vez —
 * os detalhes (quem ativou, qual protocolo) continuam vindo da Central, e a publicação no
 * {@code EventBus} é a mesma de antes. No H2 não há {@code LISTEN/NOTIFY}: lá o polling continua.
 *
 * <p><b>Nada se perde quando a escuta cai:</b> o {@code pg_notify} não guarda fila para quem não está
 * escutando, então a cada (re)conexão o núcleo sincroniza antes de voltar a escutar. E se a Central
 * não responder, a sincronização é repetida a cada {@link #ESPERA_NOVA_TENTATIVA} até responder — o
 * núcleo nunca fica com um protocolo desatualizado por ter perdido o único aviso (falha segura).
 *
 * <p><b>Por que reflexão:</b> o {@code mvp/} é compilado só com {@code javac}, sem dependências; o
 * driver do Postgres entra no classpath apenas na execução, quando {@code USINA_DB_URL} aponta para
 * Postgres ({@code dependencias.ps1}). {@code getNotifications} é API do driver
 * ({@code org.postgresql.PGConnection}), não do JDBC padrão, então é chamado por nome — e só aqui.
 */
public final class OuvinteContingenciaBanco implements AutoCloseable {
    public static final String CANAL = "usina_evento_critico";

    static final Duration ESPERA_NOVA_TENTATIVA = Duration.ofSeconds(1);
    private static final Duration ESPERA_RECONEXAO = Duration.ofSeconds(2);
    private static final int ESPERA_NOTIFICACAO_MS = 1_000;

    /** O json do {@code pg_notify} sai como {@code {"tipo" : "PROTOCOLO_CONTINGENCIA_ATIVADO", ...}}. */
    private static final Pattern AVISO_DE_PROTOCOLO =
        Pattern.compile("\"tipo\"\\s*:\\s*\"PROTOCOLO_CONTINGENCIA_(ATIVADO|ENCERRADO)\"");

    private final ConexaoBanco banco;
    private final SincronizadorContingencia sincronizador;
    private volatile boolean rodando;
    private Thread escuta;

    public OuvinteContingenciaBanco(ConexaoBanco banco, SincronizadorContingencia sincronizador) {
        if (!banco.isPostgres()) {
            throw new IllegalArgumentException("LISTEN/NOTIFY só existe no Postgres: " + banco.descricao());
        }
        this.banco = banco;
        this.sincronizador = sincronizador;
    }

    /** Se o aviso do banco é de protocolo de contingência (o canal também leva alarme e falha). */
    public static boolean isAvisoDeProtocolo(String payload) {
        return payload != null && AVISO_DE_PROTOCOLO.matcher(payload).find();
    }

    public synchronized void iniciar() {
        if (escuta != null) {
            return;
        }
        rodando = true;
        escuta = new Thread(this::escutar, "contingencia-listen");
        escuta.setDaemon(true);
        escuta.start();
    }

    @Override
    public synchronized void close() {
        rodando = false;
        if (escuta != null) {
            escuta.interrupt();
            escuta = null;
        }
    }

    private void escutar() {
        boolean avisouQueda = false;
        while (rodando) {
            try (Connection conexao = banco.abrir()) {
                try (Statement sql = conexao.createStatement()) {
                    sql.execute("LISTEN " + CANAL);
                }
                Object pg = conexao.unwrap(Class.forName("org.postgresql.PGConnection"));
                Method getNotifications = Class.forName("org.postgresql.PGConnection")
                    .getMethod("getNotifications", int.class);
                Method getParameter = Class.forName("org.postgresql.PGNotification").getMethod("getParameter");

                System.out.println("[CONTINGENCIA] Escutando o banco (" + CANAL + "): protocolo chega na hora, sem polling.");
                avisouQueda = false;
                // Já escutando: o que mudou enquanto a escuta estava fora entra nesta sincronização.
                sincronizarAteConseguir();

                while (rodando) {
                    Object[] avisos = (Object[]) getNotifications.invoke(pg, ESPERA_NOTIFICACAO_MS);
                    if (avisos == null) {
                        continue;
                    }
                    for (Object aviso : avisos) {
                        if (isAvisoDeProtocolo((String) getParameter.invoke(aviso))) {
                            sincronizarAteConseguir();
                            break; // uma sincronização já traz todos os protocolos do lote
                        }
                    }
                }
            } catch (SQLException | InvocationTargetException falha) {
                if (!rodando) {
                    return;
                }
                if (!avisouQueda) {
                    avisouQueda = true;
                    System.out.println("[CONTINGENCIA] Escuta do banco caiu (" + mensagem(falha)
                        + "); reabrindo. Estado atual mantido até lá.");
                }
                if (!dormir(ESPERA_RECONEXAO)) {
                    return;
                }
            } catch (ReflectiveOperationException semDriver) {
                // Driver do Postgres fora do classpath: configuração errada, não falha passageira.
                throw new IllegalStateException("Driver do Postgres sem a API de LISTEN/NOTIFY no classpath.", semDriver);
            }
        }
    }

    /** Sincroniza; se a Central não responder, tenta de novo até responder (falha segura). */
    private void sincronizarAteConseguir() {
        while (rodando && !sincronizador.sincronizar()) {
            if (!dormir(ESPERA_NOVA_TENTATIVA)) {
                return;
            }
        }
    }

    private boolean dormir(Duration espera) {
        try {
            Thread.sleep(espera.toMillis());
            return true;
        } catch (InterruptedException interrompido) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String mensagem(Exception falha) {
        Throwable causa = falha instanceof InvocationTargetException alvo && alvo.getCause() != null ? alvo.getCause() : falha;
        return causa.getMessage();
    }
}
