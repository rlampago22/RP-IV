package br.edu.unipampa.usina.livroturno;

import br.edu.unipampa.usina.autenticacao.AuditoriaAutenticacao;
import br.edu.unipampa.usina.autenticacao.RegistroAutenticacao;
import br.edu.unipampa.usina.autenticacao.Usuario;
import br.edu.unipampa.usina.autenticacao.UsuarioRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issue #115 — regra do livro de turno: validar, gravar com o autor da sessão e listar por período.
 *
 * <p>Cada gravação também entra na trilha encadeada por hash (RNF03), como as ações de emergência.
 */
@Service
public class LivroTurnoService {
    public static final int TEXTO_MAXIMO = 1000;
    public static final int DESTINATARIO_MAXIMO = 160;
    /** Um relatório cobre no máximo alguns dias; sem teto, um período aberto traria o livro inteiro. */
    static final Duration PERIODO_MAXIMO = Duration.ofDays(31);
    private static final String METODO = "LIVRO_TURNO";

    private final EntradaLivroTurnoRepository entradas;
    private final UsuarioRepository usuarios;
    private final AuditoriaAutenticacao auditoria;
    private final JdbcTemplate jdbc;

    public LivroTurnoService(EntradaLivroTurnoRepository entradas, UsuarioRepository usuarios,
                             AuditoriaAutenticacao auditoria, JdbcTemplate jdbc) {
        this.entradas = entradas;
        this.usuarios = usuarios;
        this.auditoria = auditoria;
        this.jdbc = jdbc;
    }

    /** Entradas de {@code [de, ate]}; {@code reatorId} nulo traz todos os reatores (opção "Todos"). */
    @Transactional(readOnly = true)
    public List<EntradaLivroTurno> listar(String reatorId, Instant de, Instant ate) {
        if (de == null || ate == null || ate.isBefore(de)) {
            throw new IllegalArgumentException("Informe o período: 'de' e 'ate', com 'ate' depois de 'de'.");
        }
        if (Duration.between(de, ate).compareTo(PERIODO_MAXIMO) > 0) {
            throw new IllegalArgumentException("Período de no máximo " + PERIODO_MAXIMO.toDays() + " dias.");
        }
        return reatorId == null
            ? entradas.findByRegistradoEmBetweenOrderByRegistradoEmAscIdAsc(de, ate)
            : entradas.findByReatorIdAndRegistradoEmBetweenOrderByRegistradoEmAscIdAsc(reatorId, de, ate);
    }

    /**
     * Grava uma entrada nova. O autor é sempre quem está na sessão ({@code email}); a tela não tem
     * como escolher em nome de quem escreve.
     */
    @Transactional
    public EntradaLivroTurno registrar(String reatorId, EntradaLivroTurno.Tipo tipo, String texto,
                                       String destinatario, Long corrigeId, String email) {
        if (reatorId == null || reatorId.isBlank() || !reatorExiste(reatorId)) {
            throw new IllegalArgumentException("Reator desconhecido.");
        }
        if (tipo == null) {
            throw new IllegalArgumentException("Tipo de registro inválido.");
        }
        String textoLimpo = texto == null ? "" : texto.trim();
        if (textoLimpo.isEmpty()) {
            throw new IllegalArgumentException("Escreva o registro.");
        }
        if (textoLimpo.length() > TEXTO_MAXIMO) {
            throw new IllegalArgumentException("Registro com no máximo " + TEXTO_MAXIMO + " caracteres.");
        }
        String destinatarioLimpo = destinatario == null || destinatario.isBlank() ? null : destinatario.trim();
        if (destinatarioLimpo != null && tipo != EntradaLivroTurno.Tipo.PASSAGEM_TURNO) {
            throw new IllegalArgumentException("Destinatário só existe na passagem de turno.");
        }
        if (destinatarioLimpo != null && destinatarioLimpo.length() > DESTINATARIO_MAXIMO) {
            throw new IllegalArgumentException("Destinatário com no máximo " + DESTINATARIO_MAXIMO + " caracteres.");
        }
        if (corrigeId != null && !entradas.existsById(corrigeId)) {
            throw new IllegalArgumentException("A entrada corrigida não existe.");
        }

        Usuario usuario = usuarios.findByEmailIgnoreCase(email).orElse(null);
        String nome = usuario == null ? email : usuario.getNome();
        EntradaLivroTurno entrada = entradas.save(new EntradaLivroTurno(
            reatorId, tipo, textoLimpo, destinatarioLimpo, corrigeId, email, nome, Instant.now()));
        auditoria.save(new RegistroAutenticacao(usuario, email, "LIVRO_TURNO_REGISTRADO", METODO));
        return entrada;
    }

    private boolean reatorExiste(String reatorId) {
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM nucleo.reator WHERE id = ?", Integer.class, reatorId);
        return total != null && total > 0;
    }
}
