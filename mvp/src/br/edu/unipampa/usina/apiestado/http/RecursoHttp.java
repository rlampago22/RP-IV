package br.edu.unipampa.usina.apiestado.http;

/**
 * Um recurso da API (estado, cenários, alarmes...) declara suas próprias rotas no
 * {@link RoteadorHttp}. Adicionar ou remover endpoints não mexe no roteador nem nos outros recursos.
 */
@FunctionalInterface
public interface RecursoHttp {
    void registrarRotas(RoteadorHttp roteador);
}
