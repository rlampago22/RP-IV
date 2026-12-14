package br.edu.unipampa.usina.segurancaacesso;

import java.time.Instant;
import java.util.UUID;

/**
 * RF08 / UC04 — registro de tentativa de acesso a área restrita.
 */
public final class RegistroAcesso {
    private final String id;
    private final String credencial;
    private final String area;
    private final String resultado;
    private final Instant ocorridoEm;

    public RegistroAcesso(String credencial, String area, String resultado) {
        this(UUID.randomUUID().toString(), credencial, area, resultado, Instant.now());
    }

    private RegistroAcesso(String id, String credencial, String area, String resultado, Instant ocorridoEm) {
        this.id = id;
        this.credencial = credencial != null ? credencial : "";
        this.area = area != null ? area : "";
        this.resultado = resultado != null ? resultado : "FALHA";
        this.ocorridoEm = ocorridoEm;
    }

    /** RF08/RNF09 — reconstrói um registro já persistido pelo {@link RegistroAcessoRepositorio}. */
    static RegistroAcesso reconstituir(String id, String credencial, String area, String resultado, Instant ocorridoEm) {
        return new RegistroAcesso(id, credencial, area, resultado, ocorridoEm);
    }

    public String getId() {
        return id;
    }

    public String getCredencial() {
        return credencial;
    }

    public String getArea() {
        return area;
    }

    public String getResultado() {
        return resultado;
    }

    public Instant getOcorridoEm() {
        return ocorridoEm;
    }

    /** Compatível com o esqueleto legado — já persistido no construtor via facade. */
    public void registrar(String credencialIgnorada, String areaIgnorada, String resultadoIgnorado) {
        // Instantâneo: o registro é imutável após a criação pela facade.
    }
}
