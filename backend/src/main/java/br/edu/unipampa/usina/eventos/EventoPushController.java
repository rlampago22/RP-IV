package br.edu.unipampa.usina.eventos;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Canal de push da Central (Observer V2) — server push moderno com SSE.
 *
 * <p>São duas pontas:
 *
 * <ul>
 *   <li>{@code GET /api/eventos} — o navegador abre um {@code EventSource} e a conexão
 *       fica pendurada num {@link SseEmitter}. Exige sessão autenticada, ao contrário da
 *       API do núcleo na porta 8080.
 *   <li>{@code POST /api/eventos/publicar} — ponte interna: o processo do {@code mvp/}
 *       chama esta rota a cada evento crítico do {@code EventBus}, e aqui o evento é espalhado
 *       para todos os emitters abertos. No Postgres o núcleo não chama esta rota: quem dispara é
 *       o trigger do banco, pelo {@link OuvinteGatilhoBanco} (#108).
 * </ul>
 *
 * <p>Os emitters e a distribuição ficam no {@link CanalSse}, compartilhado pelas duas origens.
 *
 * <p>O Spring não tem referência ao {@code EventBus}, que vive no outro processo — daí a
 * rota de publicação. Ela só aceita chamada de loopback, porque é um canal interno entre
 * os dois processos da mesma máquina, não parte da API pública.
 */
@RestController
@RequestMapping("/api/eventos")
public class EventoPushController {

    private final CanalSse canal;

    public EventoPushController(CanalSse canal) {
        this.canal = canal;
    }

    @GetMapping
    public SseEmitter assinar() {
        return canal.assinar();
    }

    @PostMapping("/publicar")
    public ResponseEntity<Void> publicar(
        @RequestBody Map<String, Object> corpo,
        HttpServletRequest requisicao
    ) {
        if (!veioDeLoopback(requisicao)) {
            return ResponseEntity.status(403).build();
        }

        String tipo = String.valueOf(corpo.getOrDefault("tipo", "snapshot"));
        canal.distribuir(tipo, corpo.get("estado"));
        return ResponseEntity.accepted().build();
    }

    public int conectados() {
        return canal.conectados();
    }

    private static boolean veioDeLoopback(HttpServletRequest requisicao) {
        String origem = requisicao.getRemoteAddr();
        return "127.0.0.1".equals(origem) || "0:0:0:0:0:0:0:1".equals(origem) || "::1".equals(origem);
    }
}
