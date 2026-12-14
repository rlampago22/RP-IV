package br.edu.unipampa.usina.apiestado;

import br.edu.unipampa.usina.historicooperacional.FiltroHistorico;
import br.edu.unipampa.usina.historicooperacional.ResultadoConsulta;
import br.edu.unipampa.usina.historicooperacional.ResumoDia;
import br.edu.unipampa.usina.historicooperacional.ResumoOperacional;
import br.edu.unipampa.usina.historicooperacional.SnapshotOperacional;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * Serializador JSON manual (Zero External Dependencies) da consulta ao histórico (RF16).
 * Contrato documentado em docs/api-estado-contrato.md.
 */
public final class HistoricoJson {
    private HistoricoJson() {}

    public static String escrever(ResultadoConsulta resultado, FiltroHistorico filtro) {
        StringBuilder json = new StringBuilder();
        json.append('{');
        json.append("\"total\":").append(resultado.total()).append(',');
        json.append("\"retornados\":").append(resultado.registros().size()).append(',');
        json.append("\"truncado\":").append(resultado.truncado()).append(',');
        json.append("\"filtro\":").append(filtro(filtro)).append(',');
        json.append("\"registros\":").append(registros(resultado.registros()));
        json.append('}');
        return json.toString();
    }

    /** Lista de saídas de operação (dia local + operador) para o primeiro nível do T06. */
    public static String escreverDias(List<ResumoDia> dias, FiltroHistorico filtro, ZoneId fuso) {
        StringBuilder json = new StringBuilder();
        json.append('{');
        json.append("\"fusoHorario\":").append(texto(fuso.getId())).append(',');
        json.append("\"total\":").append(dias.size()).append(',');
        json.append("\"filtro\":").append(filtro(filtro)).append(',');
        json.append("\"dias\":[");
        for (int i = 0; i < dias.size(); i++) {
            ResumoDia d = dias.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append('{')
                .append("\"dia\":").append(texto(d.dia().toString())).append(',')
                .append("\"operador\":").append(texto(d.operador())).append(',')
                .append("\"origemOperador\":").append(texto(d.origemOperador().name())).append(',')
                .append("\"primeiroRegistro\":").append(texto(d.primeiroRegistro().toString())).append(',')
                .append("\"ultimoRegistro\":").append(texto(d.ultimoRegistro().toString())).append(',')
                .append("\"ciclos\":").append(d.ciclos()).append(',')
                .append("\"ciclosComAlarme\":").append(d.ciclosComAlarme()).append(',')
                .append("\"ciclosEmObservacao\":").append(d.ciclosEmObservacao()).append(',')
                .append("\"ciclosComFalha\":").append(d.ciclosComFalha()).append(',')
                .append("\"sensoresEnvolvidos\":").append(papeis(d.sensoresEnvolvidos())).append(',')
                .append("\"piorStatus\":").append(texto(d.piorStatus()))
                .append('}');
        }
        json.append("]}");
        return json.toString();
    }

    /** Issue #115 — resumo operacional do período (bloco do "Relatório do dia"). */
    public static String escreverResumo(ResumoOperacional.Resumo r, FiltroHistorico filtro) {
        StringBuilder json = new StringBuilder();
        json.append('{');
        json.append("\"filtro\":").append(filtro(filtro)).append(',');
        json.append("\"leituras\":").append(r.leituras()).append(',');
        json.append("\"primeiraLeitura\":").append(instante(r.primeiraLeitura())).append(',');
        json.append("\"ultimaLeitura\":").append(instante(r.ultimaLeitura())).append(',');
        json.append("\"lacunaSegundos\":").append(ResumoOperacional.LACUNA.toSeconds()).append(',');
        json.append("\"reatores\":").append(papeis(r.reatores())).append(',');
        json.append("\"parametros\":{");
        int i = 0;
        for (Map.Entry<String, ResumoOperacional.Estatistica> p : r.parametros().entrySet()) {
            if (i++ > 0) {
                json.append(',');
            }
            json.append(texto(p.getKey())).append(":{")
                .append("\"minimo\":").append(p.getValue().minimo()).append(',')
                .append("\"media\":").append(Math.round(p.getValue().media() * 100) / 100.0).append(',')
                .append("\"maximo\":").append(p.getValue().maximo()).append('}');
        }
        json.append("},\"porStatus\":{");
        i = 0;
        for (Map.Entry<String, ResumoOperacional.StatusNoPeriodo> s : r.porStatus().entrySet()) {
            if (i++ > 0) {
                json.append(',');
            }
            json.append(texto(s.getKey())).append(":{")
                .append("\"leituras\":").append(s.getValue().leituras()).append(',')
                .append("\"segundos\":").append(s.getValue().segundos()).append('}');
        }
        json.append("},\"totalOcorrencias\":").append(r.totalOcorrencias()).append(',');
        json.append("\"ocorrencias\":[");
        for (i = 0; i < r.ocorrencias().size(); i++) {
            ResumoOperacional.Ocorrencia o = r.ocorrencias().get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append('{')
                .append("\"reatorId\":").append(texto(o.reatorId())).append(',')
                .append("\"inicio\":").append(instante(o.inicio())).append(',')
                .append("\"fim\":").append(instante(o.fim())).append(',')
                .append("\"piorStatus\":").append(texto(o.piorStatus())).append(',')
                .append("\"sensores\":").append(papeis(o.sensores())).append(',')
                .append("\"leituras\":").append(o.leituras()).append(',')
                .append("\"emAndamento\":").append(o.emAndamento())
                .append('}');
        }
        json.append("],\"leiturasComFalha\":").append(r.leiturasComFalha()).append(',');
        json.append("\"sensoresComFalha\":").append(papeis(r.sensoresComFalha())).append(',');
        json.append("\"totalTurnos\":").append(r.totalTurnos()).append(',');
        json.append("\"turnos\":[");
        for (i = 0; i < r.turnos().size(); i++) {
            ResumoOperacional.Turno o = r.turnos().get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append('{')
                .append("\"nome\":").append(texto(o.nome())).append(',')
                .append("\"origem\":").append(texto(o.origem().name())).append(',')
                .append("\"inicio\":").append(instante(o.inicio())).append(',')
                .append("\"fim\":").append(instante(o.fim())).append(',')
                .append("\"leituras\":").append(o.leituras())
                .append('}');
        }
        json.append("]}");
        return json.toString();
    }

    private static String instante(Instant valor) {
        return valor == null ? "null" : texto(valor.toString());
    }

    private static String filtro(FiltroHistorico filtro) {
        return "{"
            + "\"de\":" + (filtro.de() == null ? "null" : texto(filtro.de().toString())) + ','
            + "\"ate\":" + (filtro.ate() == null ? "null" : texto(filtro.ate().toString())) + ','
            + "\"temperatura\":" + faixa(filtro.temperatura()) + ','
            + "\"pressao\":" + faixa(filtro.pressao()) + ','
            + "\"radiacao\":" + faixa(filtro.radiacao()) + ','
            + "\"fluxo\":" + faixa(filtro.fluxo()) + ','
            + "\"operador\":" + (filtro.operador() == null ? "null" : texto(filtro.operador())) + ','
            + "\"reatorId\":" + (filtro.reatorId() == null ? "null" : texto(filtro.reatorId()))
            + "}";
    }

    private static String faixa(FiltroHistorico.Faixa faixa) {
        return "{\"min\":" + (faixa.min() == null ? "null" : faixa.min())
            + ",\"max\":" + (faixa.max() == null ? "null" : faixa.max()) + "}";
    }

    private static String registros(List<SnapshotOperacional> registros) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < registros.size(); i++) {
            SnapshotOperacional r = registros.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append('{')
                .append("\"reatorId\":").append(texto(r.reatorId())).append(',')
                .append("\"instante\":").append(texto(r.instante().toString())).append(',')
                .append("\"temperatura\":").append(r.temperatura()).append(',')
                .append("\"pressao\":").append(r.pressao()).append(',')
                .append("\"radiacao\":").append(r.radiacao()).append(',')
                .append("\"fluxoResfriamento\":").append(r.fluxoResfriamento()).append(',')
                .append("\"sensoresEmAlarme\":").append(papeis(r.sensoresEmAlarme())).append(',')
                .append("\"sensoresReconhecidos\":").append(papeis(r.sensoresReconhecidos())).append(',')
                .append("\"sensoresEmObservacao\":").append(papeis(r.sensoresEmObservacao())).append(',')
                .append("\"sensoresEmFalha\":").append(papeis(r.sensoresEmFalha())).append(',')
                .append("\"status\":").append(texto(r.statusDerivado())).append(',')
                .append("\"operador\":").append(texto(r.operador())).append(',')
                .append("\"papeisOperador\":").append(papeis(r.papeisOperador())).append(',')
                .append("\"origemOperador\":").append(texto(r.origemOperador().name()))
                .append('}');
        }
        return json.append(']').toString();
    }

    private static String papeis(List<String> papeis) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < papeis.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append(texto(papeis.get(i)));
        }
        return json.append(']').toString();
    }

    private static String texto(String valor) {
        StringBuilder json = new StringBuilder(valor.length() + 2);
        json.append('"');
        for (int i = 0; i < valor.length(); i++) {
            char c = valor.charAt(i);
            switch (c) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                case '\n' -> json.append("\\n");
                case '\r' -> json.append("\\r");
                case '\t' -> json.append("\\t");
                default -> {
                    if (c < 0x20) {
                        json.append(String.format("\\u%04x", (int) c));
                    } else {
                        json.append(c);
                    }
                }
            }
        }
        return json.append('"').toString();
    }
}
