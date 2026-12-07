-- Issue #108 (Marco 2, pedido do professor em 23/11): o push de dado crítico passa a nascer no
-- BANCO, com CREATE TRIGGER + pg_notify, em vez de no código Java do núcleo.
--
-- SÓ POSTGRES. Este arquivo fica em db/vendor/postgresql, que só entra no Flyway pelo perfil
-- "postgres" (application-postgres.yml). O H2 (perfil padrão do backend e testes do mvp/) não tem
-- plpgsql nem pg_notify e nunca vê este arquivo; lá o push continua saindo do
-- EncaminhadorEventosSpring, como antes.
--
-- NUMERAÇÃO: V9 é ocupado aqui. A próxima migração comum (db/migration) deve ser V10, senão o
-- Postgres acusa versão repetida.
--
-- Caminho do evento:
--   INSERT/UPDATE na tabela  ->  trigger  ->  pg_notify('usina_evento_critico', json)
--   ->  OuvinteGatilhoBanco (Spring, LISTEN)  ->  CanalSse  ->  EventSource no navegador
--   ->  OuvinteContingenciaBanco (núcleo, LISTEN; só os eventos de protocolo) -> sincroniza na hora
--
-- O json leva só o tipo e a chave do que mudou; o snapshot completo que o front espera é buscado
-- pelo Spring na API do núcleo, no momento do disparo.

-- 1. Leitura crítica: valor fora da faixa segura, ou falha de sensor, gravados no histórico.
--
-- O núcleo grava uma linha em nucleo.historico_operacional a cada mudança de condição de um
-- reator e a cada ciclo completo de leituras, com o último valor de cada parâmetro RF-1.
--
-- ALARME_EMITIDO: QUEM DECIDE É O BANCO. A função nucleo.tipos_fora_da_faixa compara os valores
-- da linha com limite_minimo/limite_maximo do cadastro (nucleo.sensor_reator, V8) — mesma regra do
-- AvaliadorFaixaSegura do núcleo: valor < limite_minimo OU valor > limite_maximo. O trigger não lê
-- a coluna sensores_em_alarme, que é o veredito do Java.
--   Só notifica parâmetro que ENTROU fora da faixa nesta linha (não estava fora na linha anterior
--   do mesmo reator, avaliada com os mesmos limites). Sem isso, cada ciclo de leituras com o valor
--   ainda fora da faixa dispararia um push novo.
--
-- FALHA_SENSOR_DETECTADA: falha é o sensor parar de responder, não um valor — não há faixa a
-- avaliar. A coluna sensores_em_falha já é "falhas desde a última linha" (o núcleo zera a cada
-- gravação), então basta não estar vazia.
--
-- IMPORTAÇÃO DO CSV LEGADO: na primeira vez em Postgres o núcleo importa o histórico antigo
-- (milhares de linhas, muitas fora da faixa) numa transação só, marcada com
-- set_config('usina.importacao_legado', 'on', true) (RegistroHistorico.importarCsvLegado). Essas
-- linhas não notificam: são passado, não leitura acontecendo agora. A marca é local à transação e
-- some no commit.
CREATE OR REPLACE FUNCTION nucleo.tipos_fora_da_faixa(
  p_reator_id VARCHAR,
  p_temperatura DOUBLE PRECISION,
  p_pressao DOUBLE PRECISION,
  p_radiacao DOUBLE PRECISION,
  p_fluxo DOUBLE PRECISION
) RETURNS TEXT[]
LANGUAGE sql STABLE AS $$
  SELECT coalesce(array_agg(s.tipo ORDER BY s.sensor_id), '{}')
    FROM nucleo.sensor_reator s
    JOIN (VALUES ('TEMPERATURA', p_temperatura),
                 ('PRESSAO', p_pressao),
                 ('RADIACAO', p_radiacao),
                 ('FLUXO_RESFRIAMENTO', p_fluxo)) AS v(tipo, valor)
      ON v.tipo = s.tipo
   WHERE s.reator_id = p_reator_id
     AND (v.valor < s.limite_minimo OR v.valor > s.limite_maximo);
$$;

CREATE OR REPLACE FUNCTION nucleo.notificar_leitura_critica() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
  anterior nucleo.historico_operacional%ROWTYPE;
  fora_agora TEXT[];
  fora_antes TEXT[] := '{}';
  novos TEXT[];
BEGIN
  IF current_setting('usina.importacao_legado', true) = 'on' THEN
    RETURN NEW;
  END IF;

  fora_agora := nucleo.tipos_fora_da_faixa(
    NEW.reator_id, NEW.temperatura, NEW.pressao, NEW.radiacao, NEW.fluxo_resfriamento);

  IF cardinality(fora_agora) > 0 THEN
    SELECT * INTO anterior
      FROM nucleo.historico_operacional h
     WHERE h.reator_id = NEW.reator_id
       AND h.sequencia < NEW.sequencia
     ORDER BY h.sequencia DESC
     LIMIT 1;
    IF FOUND THEN
      fora_antes := nucleo.tipos_fora_da_faixa(
        anterior.reator_id, anterior.temperatura, anterior.pressao, anterior.radiacao,
        anterior.fluxo_resfriamento);
    END IF;

    SELECT coalesce(array_agg(t), '{}') INTO novos
      FROM unnest(fora_agora) AS t
     WHERE NOT (t = ANY (fora_antes));

    IF cardinality(novos) > 0 THEN
      PERFORM pg_notify('usina_evento_critico', json_build_object(
        'tipo', 'ALARME_EMITIDO',
        'tabela', 'nucleo.historico_operacional',
        'reatorId', NEW.reator_id,
        'sequencia', NEW.sequencia,
        'foraDaFaixa', novos
      )::text);
    END IF;
  END IF;

  IF NEW.sensores_em_falha <> '' THEN
    PERFORM pg_notify('usina_evento_critico', json_build_object(
      'tipo', 'FALHA_SENSOR_DETECTADA',
      'tabela', 'nucleo.historico_operacional',
      'reatorId', NEW.reator_id,
      'sequencia', NEW.sequencia
    )::text);
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_push_leitura_critica ON nucleo.historico_operacional;
CREATE TRIGGER trg_push_leitura_critica
  AFTER INSERT ON nucleo.historico_operacional
  FOR EACH ROW EXECUTE FUNCTION nucleo.notificar_leitura_critica();

-- 2. Protocolo de contingência (RF10 / #99): ativação e encerramento gravados em emergencia (V5).
--
-- Segue as transições de Emergencia.Status: ABERTA -> PROTOCOLO_ATIVO dispara a ativação;
-- PROTOCOLO_ATIVO -> ENCERRADA dispara o encerramento. Emergência encerrada sem protocolo ativo
-- não é contingência e não notifica.
CREATE OR REPLACE FUNCTION notificar_protocolo_contingencia() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
  tipo_evento TEXT;
BEGIN
  IF NEW.status = 'PROTOCOLO_ATIVO' AND OLD.status IS DISTINCT FROM 'PROTOCOLO_ATIVO' THEN
    tipo_evento := 'PROTOCOLO_CONTINGENCIA_ATIVADO';
  ELSIF OLD.status = 'PROTOCOLO_ATIVO' AND NEW.status = 'ENCERRADA' THEN
    tipo_evento := 'PROTOCOLO_CONTINGENCIA_ENCERRADO';
  ELSE
    RETURN NEW;
  END IF;

  PERFORM pg_notify('usina_evento_critico', json_build_object(
    'tipo', tipo_evento,
    'tabela', 'emergencia',
    'emergenciaId', NEW.id
  )::text);
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_push_protocolo_contingencia ON emergencia;
CREATE TRIGGER trg_push_protocolo_contingencia
  AFTER UPDATE OF status ON emergencia
  FOR EACH ROW EXECUTE FUNCTION notificar_protocolo_contingencia();
