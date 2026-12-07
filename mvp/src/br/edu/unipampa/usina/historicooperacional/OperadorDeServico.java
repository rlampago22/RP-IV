package br.edu.unipampa.usina.historicooperacional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Quem está de serviço no momento em que o histórico é gravado.
 *
 * <p>O {@code mvp/} roda em processo separado da autenticação (Spring Boot em {@code backend/},
 * porta 8081, sessão por cookie server-side). {@link Origem} viaja junto com o nome: o relatório
 * precisa dizer se o operador foi <b>declarado</b> ou <b>verificado</b>, em vez de afirmar
 * autenticação que não houve.
 *
 * <p><b>Sessão validada vence se não for renovada</b> (issue #115): a tela renova a cada 30 s
 * enquanto o usuário está na Central. Sem renovação por {@link #VALIDADE_SESSAO} — navegador
 * fechado sem "Sair", sessão expirada — o turno volta a {@link Origem#NAO_IDENTIFICADO}, em vez
 * de o nome de quem foi embora continuar assinando as leituras.
 */
public final class OperadorDeServico {
    public static final Duration VALIDADE_SESSAO = Duration.ofSeconds(90);

    public enum Origem {
        /** Ninguém se identificou (ou a sessão validada venceu sem renovação). */
        NAO_IDENTIFICADO,
        /** Nome informado pela interface, sem validação no processo do mvp. */
        DECLARADO_PELA_UI,
        /** Identidade confirmada contra a sessão autenticada da Central ({@code /api/auth/me}). */
        SESSAO_VALIDADA
    }

    /** Leitura consistente dos três campos de uma vez (o histórico grava os três juntos). */
    public record Identificacao(String nome, List<String> papeis, Origem origem) { }

    private final Clock relogio;
    private String nome = "";
    private List<String> papeis = List.of();
    private Origem origem = Origem.NAO_IDENTIFICADO;
    private Instant identificadoEm;
    private Instant renovadoEm;

    public OperadorDeServico() {
        this(Clock.systemUTC());
    }

    public OperadorDeServico(Clock relogio) {
        this.relogio = relogio;
    }

    public synchronized void identificar(String nome, List<String> papeis, Origem origem) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("O operador de serviço precisa de um nome.");
        }
        if (origem == null || origem == Origem.NAO_IDENTIFICADO) {
            throw new IllegalArgumentException(
                "Informe a origem da identificação (DECLARADO_PELA_UI ou SESSAO_VALIDADA).");
        }
        Instant agora = relogio.instant();
        boolean mesmoTurno = this.origem == origem && this.nome.equals(nome.trim());
        this.nome = nome.trim();
        this.papeis = papeis == null ? List.of() : List.copyOf(papeis);
        this.origem = origem;
        // Renovar não reabre o turno: "identificado desde" continua sendo o início.
        this.identificadoEm = mesmoTurno && identificadoEm != null ? identificadoEm : agora;
        this.renovadoEm = agora;
    }

    public synchronized void liberar() {
        this.nome = "";
        this.papeis = List.of();
        this.origem = Origem.NAO_IDENTIFICADO;
        this.identificadoEm = null;
        this.renovadoEm = null;
    }

    private void expirarSeVencido() {
        if (origem == Origem.SESSAO_VALIDADA
            && Duration.between(renovadoEm, relogio.instant()).compareTo(VALIDADE_SESSAO) > 0) {
            liberar();
        }
    }

    public synchronized Identificacao atual() {
        expirarSeVencido();
        return new Identificacao(nome, papeis, origem);
    }

    public synchronized String nome() {
        expirarSeVencido();
        return nome;
    }

    public synchronized List<String> papeis() {
        expirarSeVencido();
        return papeis;
    }

    public synchronized Origem origem() {
        expirarSeVencido();
        return origem;
    }

    public synchronized Instant identificadoEm() {
        expirarSeVencido();
        return identificadoEm;
    }

    public synchronized boolean identificado() {
        expirarSeVencido();
        return origem != Origem.NAO_IDENTIFICADO;
    }
}
