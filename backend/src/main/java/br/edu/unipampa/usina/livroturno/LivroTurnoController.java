package br.edu.unipampa.usina.livroturno;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Issue #115 — livro de turno, o conteúdo real do "Relatório do dia" da tela Histórico.
 *
 * <ul>
 *   <li>{@code GET /api/livro-turno?de=&ate=&reator=} — entradas do período (instantes ISO-8601; o
 *       front manda o dia local, como no histórico). Sem {@code reator}, todos os reatores.
 *   <li>{@code POST /api/livro-turno} — registra uma entrada; o autor é quem está na sessão.
 * </ul>
 *
 * <p><b>Não há rota de editar nem de apagar</b>: o livro é append-only. Correção é um POST com
 * {@code corrigeId} apontando a entrada anterior.
 */
@RestController
@RequestMapping("/api/livro-turno")
@PreAuthorize("hasAnyRole('OPERADOR_REATOR', 'SUPERVISAO_CENTRAL', 'ADMINISTRADOR_SISTEMA')")
public class LivroTurnoController {
    public record NovaEntrada(String reatorId, String tipo, String texto, String destinatario, Long corrigeId) { }

    public record EntradaResponse(Long id, String reatorId, String tipo, String texto, String destinatario,
                                  Long corrigeId, String autorNome, String autorEmail, Instant registradoEm) { }

    private final LivroTurnoService livro;

    public LivroTurnoController(LivroTurnoService livro) {
        this.livro = livro;
    }

    @GetMapping
    public List<EntradaResponse> listar(@RequestParam String de, @RequestParam String ate,
                                        @RequestParam(required = false) String reator) {
        String filtro = reator == null || reator.isBlank() ? null : reator.trim();
        return livro.listar(filtro, instante(de, "de"), instante(ate, "ate")).stream()
            .map(LivroTurnoController::resposta)
            .toList();
    }

    @PostMapping
    public ResponseEntity<EntradaResponse> registrar(@RequestBody NovaEntrada nova, Authentication authentication) {
        EntradaLivroTurno.Tipo tipo;
        try {
            tipo = EntradaLivroTurno.Tipo.valueOf(String.valueOf(nova.tipo()));
        } catch (IllegalArgumentException invalido) {
            throw new IllegalArgumentException("Tipo de registro inválido.");
        }
        EntradaLivroTurno entrada = livro.registrar(nova.reatorId(), tipo, nova.texto(), nova.destinatario(),
            nova.corrigeId(), authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(resposta(entrada));
    }

    private static Instant instante(String valor, String campo) {
        try {
            return Instant.parse(valor);
        } catch (DateTimeParseException invalido) {
            throw new IllegalArgumentException("'" + campo + "' precisa ser um instante ISO-8601.");
        }
    }

    private static EntradaResponse resposta(EntradaLivroTurno e) {
        return new EntradaResponse(e.getId(), e.getReatorId(), e.getTipo().name(), e.getTexto(), e.getDestinatario(),
            e.getCorrigeId(), e.getAutorNome(), e.getAutorEmail(), e.getRegistradoEm());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalida(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("mensagem", ex.getMessage()));
    }
}
