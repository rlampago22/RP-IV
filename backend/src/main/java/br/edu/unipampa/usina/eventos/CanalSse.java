package br.edu.unipampa.usina.eventos;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Os navegadores conectados ao push da Central e a distribuição de eventos para eles.
 *
 * <p>Há duas origens de evento, e as duas passam por aqui, então só existe um mecanismo de
 * distribuição:
 *
 * <ul>
 *   <li>{@code POST /api/eventos/publicar} ({@link EventoPushController}): o núcleo encaminha o
 *       evento do {@code EventBus} dele. É a origem no H2.
 *   <li>{@link OuvinteGatilhoBanco}: o trigger do Postgres avisa por {@code pg_notify} (#108). É a
 *       origem no Postgres.
 * </ul>
 */
@Component
public class CanalSse {

    /** Sem timeout: o fluxo fica aberto enquanto a aba estiver aberta. */
    private static final long SEM_TIMEOUT = Long.MAX_VALUE;

    private final List<SseEmitter> inscritos = new CopyOnWriteArrayList<>();

    public SseEmitter assinar() {
        SseEmitter emissor = new SseEmitter(SEM_TIMEOUT);
        inscritos.add(emissor);
        emissor.onCompletion(() -> inscritos.remove(emissor));
        emissor.onTimeout(() -> inscritos.remove(emissor));
        emissor.onError(erro -> inscritos.remove(emissor));
        return emissor;
    }

    /** Empurra {@code estado} (o snapshot do núcleo) para todos os navegadores, com o nome {@code tipo}. */
    public void distribuir(String tipo, Object estado) {
        for (SseEmitter emissor : inscritos) {
            try {
                emissor.send(SseEmitter.event().name(tipo).data(estado, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException desconectado) {
                // aba fechada: tira da lista; o EventSource do navegador reconecta sozinho
                inscritos.remove(emissor);
            }
        }
    }

    public int conectados() {
        return inscritos.size();
    }
}
