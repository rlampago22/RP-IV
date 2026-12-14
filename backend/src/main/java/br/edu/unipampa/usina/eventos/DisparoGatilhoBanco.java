package br.edu.unipampa.usina.eventos;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * O que acontece quando o trigger do Postgres avisa um evento crítico (#108): busca o snapshot
 * atual no núcleo e o entrega ao {@link CanalSse}.
 *
 * <p>O {@code pg_notify} leva só o tipo e a chave do que mudou ({@code reatorId}/{@code sequencia}
 * ou {@code emergenciaId}), porque o front trata tudo o que chega pelo SSE como o snapshot inteiro
 * de {@code GET /api/estado}. Por isso o snapshot vem do núcleo, no momento do disparo — mesmo
 * formato que o {@code EncaminhadorEventosSpring} manda no H2, e o front não muda.
 *
 * <p><b>Protocolo de contingência:</b> o mesmo aviso do banco chega a dois ouvintes ao mesmo
 * tempo — este e o {@code OuvinteContingenciaBanco} do núcleo, que então busca o protocolo na
 * Central e o publica no {@code EventBus} dele. Se este lado pedir o snapshot primeiro, ele ainda
 * não mostra o protocolo. Então, para esses dois tipos, a busca repete até o snapshot refletir a
 * mudança (costuma levar dezenas de ms; {@link #ESPERA_CONTINGENCIA} é só o teto). Se não refletir a
 * tempo, o evento sai assim mesmo com o último snapshot — o polling do front corrige em até 2 s.
 *
 * <p>Fica separado do {@link OuvinteGatilhoBanco} (que depende do driver do Postgres) para poder
 * ser testado no H2.
 */
public class DisparoGatilhoBanco {
    private static final Logger LOG = LoggerFactory.getLogger(DisparoGatilhoBanco.class);

    static final Set<String> TIPOS_CRITICOS = Set.of(
        "ALARME_EMITIDO",
        "FALHA_SENSOR_DETECTADA",
        "PROTOCOLO_CONTINGENCIA_ATIVADO",
        "PROTOCOLO_CONTINGENCIA_ENCERRADO"
    );

    static final Duration ESPERA_CONTINGENCIA = Duration.ofSeconds(3);
    static final Duration INTERVALO_TENTATIVA = Duration.ofMillis(200);

    private final CanalSse canal;
    private final Supplier<Optional<JsonNode>> snapshotDoNucleo;
    private final ObjectMapper json;
    private final Duration esperaContingencia;
    private final Duration intervaloTentativa;

    public DisparoGatilhoBanco(CanalSse canal, Supplier<Optional<JsonNode>> snapshotDoNucleo, ObjectMapper json) {
        this(canal, snapshotDoNucleo, json, ESPERA_CONTINGENCIA, INTERVALO_TENTATIVA);
    }

    DisparoGatilhoBanco(CanalSse canal, Supplier<Optional<JsonNode>> snapshotDoNucleo, ObjectMapper json,
                        Duration esperaContingencia, Duration intervaloTentativa) {
        this.canal = canal;
        this.snapshotDoNucleo = snapshotDoNucleo;
        this.json = json;
        this.esperaContingencia = esperaContingencia;
        this.intervaloTentativa = intervaloTentativa;
    }

    /**
     * Trata o payload de um {@code pg_notify('usina_evento_critico', ...)}.
     *
     * @return se o evento foi distribuído (false: payload inválido, tipo desconhecido ou núcleo fora do ar)
     */
    public boolean tratar(String payload) {
        JsonNode aviso;
        try {
            aviso = json.readTree(payload);
        } catch (Exception invalido) {
            LOG.warn("[PUSH/BANCO] Notificação ignorada, payload inválido: {}", payload);
            return false;
        }
        String tipo = aviso.path("tipo").asText("");
        if (!TIPOS_CRITICOS.contains(tipo)) {
            LOG.warn("[PUSH/BANCO] Notificação ignorada, tipo desconhecido: {}", payload);
            return false;
        }

        Optional<JsonNode> snapshot = switch (tipo) {
            case "PROTOCOLO_CONTINGENCIA_ATIVADO" -> esperarContingencia(aviso.path("emergenciaId").asLong(), true);
            case "PROTOCOLO_CONTINGENCIA_ENCERRADO" -> esperarContingencia(aviso.path("emergenciaId").asLong(), false);
            default -> snapshotDoNucleo.get();
        };
        if (snapshot.isEmpty()) {
            LOG.warn("[PUSH/BANCO] {} veio do banco, mas o núcleo não respondeu; fica para o polling do front.", tipo);
            return false;
        }
        canal.distribuir(tipo, snapshot.get());
        return true;
    }

    /** Repete a busca até o snapshot mostrar (ou deixar de mostrar) o protocolo da emergência. */
    private Optional<JsonNode> esperarContingencia(long emergenciaId, boolean deveEstarAtivo) {
        long limite = System.nanoTime() + esperaContingencia.toNanos();
        Optional<JsonNode> ultimo = Optional.empty();
        while (true) {
            Optional<JsonNode> atual = snapshotDoNucleo.get();
            if (atual.isPresent()) {
                ultimo = atual;
                if (protocoloAtivo(atual.get(), emergenciaId) == deveEstarAtivo) {
                    return atual;
                }
            }
            if (System.nanoTime() >= limite) {
                return ultimo;
            }
            try {
                Thread.sleep(intervaloTentativa.toMillis());
            } catch (InterruptedException interrompido) {
                Thread.currentThread().interrupt();
                return ultimo;
            }
        }
    }

    /** {@code contingencia.protocolos[].emergenciaId} do snapshot (EstadoJson do núcleo). */
    static boolean protocoloAtivo(JsonNode snapshot, long emergenciaId) {
        for (JsonNode protocolo : snapshot.path("contingencia").path("protocolos")) {
            if (protocolo.path("emergenciaId").asLong(-1) == emergenciaId) {
                return true;
            }
        }
        return false;
    }
}
