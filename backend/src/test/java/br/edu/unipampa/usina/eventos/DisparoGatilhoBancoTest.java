package br.edu.unipampa.usina.eventos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Issue #108 — o que o Spring faz com cada {@code pg_notify} do trigger do Postgres. O LISTEN em
 * si ({@link OuvinteGatilhoBanco}) só roda com Postgres; esta parte roda em qualquer lugar.
 */
class DisparoGatilhoBancoTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration ESPERA_CURTA = Duration.ofMillis(300);
    private static final Duration PASSO = Duration.ofMillis(10);

    /** Canal que só anota o que seria empurrado para os navegadores. */
    static final class CanalGravado extends CanalSse {
        final List<String> tipos = new ArrayList<>();
        final List<Object> estados = new ArrayList<>();

        @Override
        public void distribuir(String tipo, Object estado) {
            tipos.add(tipo);
            estados.add(estado);
        }
    }

    private static JsonNode snapshot(String json) throws Exception {
        return JSON.readTree(json);
    }

    @Test
    void alarmeDoBancoEmpurraOSnapshotDoNucleo() throws Exception {
        CanalGravado canal = new CanalGravado();
        JsonNode estado = snapshot("{\"reatores\":[{\"reatorId\":\"R-02\"}],\"contingencia\":{\"ativa\":false,\"protocolos\":[]}}");
        DisparoGatilhoBanco disparo = new DisparoGatilhoBanco(canal, () -> Optional.of(estado), JSON);

        assertTrue(disparo.tratar(
            "{\"tipo\":\"ALARME_EMITIDO\",\"tabela\":\"nucleo.historico_operacional\",\"reatorId\":\"R-02\",\"sequencia\":7}"));

        assertEquals(List.of("ALARME_EMITIDO"), canal.tipos);
        // O front publica o que chega como o estado inteiro: tem que ser o snapshot, não o aviso do banco.
        assertSame(estado, canal.estados.get(0));
    }

    @Test
    void ativacaoDeProtocoloEsperaONucleoSincronizar() throws Exception {
        CanalGravado canal = new CanalGravado();
        JsonNode antes = snapshot("{\"contingencia\":{\"ativa\":false,\"protocolos\":[]}}");
        JsonNode depois = snapshot("{\"contingencia\":{\"ativa\":true,\"protocolos\":[{\"emergenciaId\":42}]}}");
        AtomicInteger consultas = new AtomicInteger();
        // O núcleo só enxerga o protocolo na 3ª consulta (o SincronizadorContingencia é por polling).
        DisparoGatilhoBanco disparo = new DisparoGatilhoBanco(canal,
            () -> Optional.of(consultas.incrementAndGet() < 3 ? antes : depois), JSON, ESPERA_CURTA, PASSO);

        assertTrue(disparo.tratar("{\"tipo\":\"PROTOCOLO_CONTINGENCIA_ATIVADO\",\"tabela\":\"emergencia\",\"emergenciaId\":42}"));

        assertEquals(3, consultas.get());
        assertEquals(List.of("PROTOCOLO_CONTINGENCIA_ATIVADO"), canal.tipos);
        assertSame(depois, canal.estados.get(0));
    }

    @Test
    void encerramentoEsperaOProtocoloSairDoSnapshot() throws Exception {
        CanalGravado canal = new CanalGravado();
        JsonNode ativo = snapshot("{\"contingencia\":{\"ativa\":true,\"protocolos\":[{\"emergenciaId\":42}]}}");
        JsonNode encerrado = snapshot("{\"contingencia\":{\"ativa\":false,\"protocolos\":[]}}");
        AtomicInteger consultas = new AtomicInteger();
        DisparoGatilhoBanco disparo = new DisparoGatilhoBanco(canal,
            () -> Optional.of(consultas.incrementAndGet() < 2 ? ativo : encerrado), JSON, ESPERA_CURTA, PASSO);

        assertTrue(disparo.tratar("{\"tipo\":\"PROTOCOLO_CONTINGENCIA_ENCERRADO\",\"tabela\":\"emergencia\",\"emergenciaId\":42}"));

        assertSame(encerrado, canal.estados.get(0));
    }

    @Test
    void protocoloQueNaoSincronizaATempoSaiComOUltimoSnapshot() throws Exception {
        CanalGravado canal = new CanalGravado();
        JsonNode semProtocolo = snapshot("{\"contingencia\":{\"ativa\":false,\"protocolos\":[]}}");
        DisparoGatilhoBanco disparo = new DisparoGatilhoBanco(canal,
            () -> Optional.of(semProtocolo), JSON, ESPERA_CURTA, PASSO);

        assertTrue(disparo.tratar("{\"tipo\":\"PROTOCOLO_CONTINGENCIA_ATIVADO\",\"tabela\":\"emergencia\",\"emergenciaId\":42}"));

        // Não segura o alerta para sempre: sai com o que houver, o polling do front corrige depois.
        assertEquals(List.of("PROTOCOLO_CONTINGENCIA_ATIVADO"), canal.tipos);
    }

    @Test
    void nucleoForaDoArNaoDistribui() {
        CanalGravado canal = new CanalGravado();
        DisparoGatilhoBanco disparo = new DisparoGatilhoBanco(canal, Optional::empty, JSON);

        assertFalse(disparo.tratar("{\"tipo\":\"FALHA_SENSOR_DETECTADA\",\"reatorId\":\"R-01\",\"sequencia\":3}"));
        assertTrue(canal.tipos.isEmpty());
    }

    @Test
    void avisoInvalidoOuDeTipoDesconhecidoEIgnorado() {
        CanalGravado canal = new CanalGravado();
        DisparoGatilhoBanco disparo = new DisparoGatilhoBanco(canal, () -> Optional.of(JSON.createObjectNode()), JSON);

        assertFalse(disparo.tratar("isto não é json"));
        assertFalse(disparo.tratar("{\"tipo\":\"MEDICAO_REGISTRADA\"}"));
        assertTrue(canal.tipos.isEmpty());
    }
}
