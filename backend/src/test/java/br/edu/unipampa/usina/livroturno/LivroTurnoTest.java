package br.edu.unipampa.usina.livroturno;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.edu.unipampa.usina.autenticacao.AuditoriaAutenticacao;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issue #115 — livro de turno: o autor vem da sessão, só papéis de operação gravam, nada é
 * editado nem apagado, e o relatório lista as entradas do dia/reator.
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:livro-turno;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "app.bootstrap-password=senha-de-teste",
})
@AutoConfigureMockMvc
@Transactional
class LivroTurnoTest {
    private static final String OPERADOR = "operador@usina.local";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuditoriaAutenticacao auditoria;
    @Autowired ObjectMapper json;

    private static MockHttpServletRequestBuilder comoOperador(MockHttpServletRequestBuilder requisicao) {
        return requisicao.with(user(OPERADOR).roles("OPERADOR_REATOR"));
    }

    private static MockHttpServletRequestBuilder nova(String corpo) {
        return comoOperador(post("/api/livro-turno")).contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private long registrar(String corpo) throws Exception {
        String resposta = mvc.perform(nova(corpo))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return json.readTree(resposta).get("id").asLong();
    }

    private static String hoje(String campo) {
        Instant agora = Instant.now();
        return campo.equals("de") ? agora.minus(1, ChronoUnit.HOURS).toString() : agora.plus(1, ChronoUnit.HOURS).toString();
    }

    @Test
    void operadorRegistraEAEntradaSaiComONomeDaSessao() throws Exception {
        mvc.perform(nova("{\"reatorId\":\"R-02\",\"tipo\":\"MOTIVO_ALERTA\","
                + "\"texto\":\"  Alarme de pressao por teste programado.  \"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.reatorId").value("R-02"))
            .andExpect(jsonPath("$.tipo").value("MOTIVO_ALERTA"))
            .andExpect(jsonPath("$.texto").value("Alarme de pressao por teste programado."))
            .andExpect(jsonPath("$.autorEmail").value(OPERADOR))
            .andExpect(jsonPath("$.autorNome").value("Operador de Reator"));

        mvc.perform(comoOperador(get("/api/livro-turno")
                .param("de", hoje("de")).param("ate", hoje("ate")).param("reator", "R-02")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].autorNome").value("Operador de Reator"));
    }

    @Test
    void autorEnviadoPelaTelaEIgnorado() throws Exception {
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"Teste\","
                + "\"autorEmail\":\"admin@usina.local\",\"autorNome\":\"Outra Pessoa\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.autorEmail").value(OPERADOR))
            .andExpect(jsonPath("$.autorNome").value("Operador de Reator"));
    }

    @Test
    void semSessaoOuSemPapelDeOperacaoNaoGrava() throws Exception {
        String corpo = "{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"x\"}";
        mvc.perform(post("/api/livro-turno").contentType(MediaType.APPLICATION_JSON).content(corpo))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/livro-turno").with(user("guarda@usina.local").roles("GUARDA_ACESSO"))
                .contentType(MediaType.APPLICATION_JSON).content(corpo))
            .andExpect(status().isForbidden());
        assertThat(totalEntradas()).isZero();
    }

    @Test
    void naoExisteRotaParaEditarOuApagar() throws Exception {
        long id = registrar("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"Original\"}");

        mvc.perform(comoOperador(put("/api/livro-turno/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"texto\":\"Alterado\"}"))
            .andExpect(status().is4xxClientError());
        mvc.perform(comoOperador(delete("/api/livro-turno/" + id))).andExpect(status().is4xxClientError());
        mvc.perform(comoOperador(post("/api/livro-turno/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"texto\":\"Alterado\"}"))
            .andExpect(status().is4xxClientError());

        assertThat(jdbc.queryForObject("SELECT texto FROM livro_turno_entrada WHERE id = ?", String.class, id))
            .isEqualTo("Original");
    }

    @Test
    void correcaoEUmaEntradaNovaQueApontaAAnterior() throws Exception {
        long original = registrar("{\"reatorId\":\"R-01\",\"tipo\":\"TESTE_REALIZADO\",\"texto\":\"Sensor 3 ok em 40 s\"}");
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"TESTE_REALIZADO\",\"texto\":\"Correcao: 45 s\","
                + "\"corrigeId\":" + original + "}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.corrigeId").value(original));

        assertThat(totalEntradas()).isEqualTo(2); // a original continua lá
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"x\",\"corrigeId\":999999}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void passagemDeTurnoLevaDestinatarioEOsOutrosTiposNao() throws Exception {
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"PASSAGEM_TURNO\",\"texto\":\"Turno repassado.\","
                + "\"destinatario\":\"Supervisao Central\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.destinatario").value("Supervisao Central"));
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"x\",\"destinatario\":\"Alguem\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void validaReatorTipoETexto() throws Exception {
        mvc.perform(nova("{\"reatorId\":\"R-99\",\"tipo\":\"AVISO\",\"texto\":\"x\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.mensagem").value("Reator desconhecido."));
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"FOFOCA\",\"texto\":\"x\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"   \"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(nova("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"" + "a".repeat(1001) + "\"}"))
            .andExpect(status().isBadRequest());
        assertThat(totalEntradas()).isZero();
    }

    @Test
    void listaFiltraPorReatorEPeriodoEmOrdemDeRegistro() throws Exception {
        registrar("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"primeira R-01\"}");
        registrar("{\"reatorId\":\"R-02\",\"tipo\":\"AVISO\",\"texto\":\"so R-02\"}");
        registrar("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"segunda R-01\"}");

        mvc.perform(comoOperador(get("/api/livro-turno").param("de", hoje("de")).param("ate", hoje("ate"))
                .param("reator", "R-01")))
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].texto").value("primeira R-01"))
            .andExpect(jsonPath("$[1].texto").value("segunda R-01"));
        // Sem reator ("Todos"): os três.
        mvc.perform(comoOperador(get("/api/livro-turno").param("de", hoje("de")).param("ate", hoje("ate"))))
            .andExpect(jsonPath("$.length()").value(3));
        // Período que não cobre agora: nada.
        mvc.perform(comoOperador(get("/api/livro-turno")
                .param("de", "2026-01-01T03:00:00Z").param("ate", "2026-01-02T02:59:59Z")))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void periodoInvalidoOuLongoDemaisERecusado() throws Exception {
        mvc.perform(comoOperador(get("/api/livro-turno").param("de", "ontem").param("ate", hoje("ate"))))
            .andExpect(status().isBadRequest());
        mvc.perform(comoOperador(get("/api/livro-turno")
                .param("de", "2026-01-02T00:00:00Z").param("ate", "2026-01-01T00:00:00Z")))
            .andExpect(status().isBadRequest());
        mvc.perform(comoOperador(get("/api/livro-turno")
                .param("de", "2026-01-01T00:00:00Z").param("ate", "2026-03-01T00:00:00Z")))
            .andExpect(status().isBadRequest());
    }

    @Test
    void cadaRegistroEntraNaTrilhaAuditada() throws Exception {
        long antes = auditoria.todos().stream().filter(r -> "LIVRO_TURNO_REGISTRADO".equals(r.getResultado())).count();
        registrar("{\"reatorId\":\"R-01\",\"tipo\":\"AVISO\",\"texto\":\"auditado\"}");
        long depois = auditoria.todos().stream().filter(r -> "LIVRO_TURNO_REGISTRADO".equals(r.getResultado())).count();
        assertThat(depois).isEqualTo(antes + 1);
        assertThat(auditoria.primeiroRegistroAdulterado()).isNull();
    }

    private int totalEntradas() {
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM livro_turno_entrada", Integer.class);
        return total == null ? 0 : total;
    }
}
