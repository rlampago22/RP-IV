package br.edu.unipampa.usina.livroturno;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

/**
 * Issue #115 — acesso ao livro de turno.
 *
 * <p>Estende {@link Repository}, e não {@code JpaRepository}, de propósito: assim só existem
 * gravar e consultar. Não há {@code delete} nem {@code saveAll} herdados para alguém usar sem
 * perceber — o livro é append-only também no código, não só na API.
 */
public interface EntradaLivroTurnoRepository extends Repository<EntradaLivroTurno, Long> {
    EntradaLivroTurno save(EntradaLivroTurno entrada);

    Optional<EntradaLivroTurno> findById(Long id);

    boolean existsById(Long id);

    List<EntradaLivroTurno> findByRegistradoEmBetweenOrderByRegistradoEmAscIdAsc(Instant de, Instant ate);

    List<EntradaLivroTurno> findByReatorIdAndRegistradoEmBetweenOrderByRegistradoEmAscIdAsc(
        String reatorId, Instant de, Instant ate);
}
