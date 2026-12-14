# 09 — Reavaliação da escolha de banco de dados

Atividade do Moodle (07/12): reavaliar a escolha de banco de dados, usando a planilha do board do
Miro ("Board com a tabela comparando os bancos") e rodando cenários de escala (usuários e
registros) com uma LLM.

**Ressalva de acesso:** o board do Miro é um link privado/colaborativo — não consegui abri-lo
nesta sessão (fora do que esta ferramenta consegue buscar). O exercício abaixo foi feito do mesmo
jeito que o Moodle pede (escalar usuários/registros e comparar bancos), só que com uma tabela
comparativa própria, montada a partir do que já se sabe do domínio (RF01–RF08) em vez da planilha
do Miro. **Quem tiver acesso ao board deve conferir se a tabela abaixo bate com a dele** e ajustar
se divergir.

## 1. O que o sistema grava hoje (schema `nucleo` + schema de auth)

| Tabela | Padrão de escrita | Padrão de leitura |
|---|---|---|
| `historico_operacional` | 1 INSERT por ciclo completo de 4 sensores, por reator (alta frequência, append-only) | Consulta filtrada por período/reator/operador (RF16), exportação CSV (RF17) |
| `alarme` | 1 INSERT por alarme + poucos UPDATEs (ciclo de vida) | Lista de pendentes/todos, por reator |
| `auditoria_evento` | 1 INSERT por evento do barramento, cadeia SHA-256 (nunca UPDATE) | Verificação de integridade (recalcula a cadeia inteira) |
| `registro_acesso` | 1 INSERT por tentativa (imutável) | Lista/histórico |
| `reator` / `sensor_reator` | Poucas escritas (cadastro), muita leitura (toda simulação lê os limites) | Leitura constante, escrita rara |
| Schema auth (`backend/`) | Login, sessão, 2FA, livro de turno | Poucas linhas por usuário, consulta por sessão |

Esse perfil — **muita escrita append-only + consultas por chave/intervalo, poucos relacionamentos
complexos, consistência forte exigida na auditoria (cadeia de hash não pode corromper)** — é
exatamente o que o Postgres (relacional, ACID) foi desenhado para atender bem.

## 2. Cenários de escala

| Cenário | Usuários simultâneos | Registros (`historico_operacional`, pior caso) | Postgres ainda serve? |
|---|---|---|---|
| **Atual (RP4)** | 1–5 operadores de uma usina | ~5 reatores × 1 ciclo/poucos segundos × 1 semestre ≈ dezenas de milhares de linhas | Sim, com folga — cabe até em H2 local |
| **10×** | Dezenas de operadores, 1 usina maior ou 2–3 usinas | Centenas de milhares de linhas/ano | Sim — índice em `(reator_id, instante)` (já existe, V7) resolve a maior parte das consultas |
| **1000×** | Centenas de operadores, dezenas de usinas (multi-tenant) | Dezenas de milhões de linhas/ano | Sim, mas precisa de particionamento por `reator_id`/período (partitioning nativo do Postgres) e talvez arquivamento do histórico antigo para storage mais barato |
| **100.000×** | Milhares de usinas (hipotético, fora do domínio real) | Bilhões de linhas/ano, séries temporais de altíssima frequência | Aqui sim o perfil muda: um banco de série temporal dedicado (TimescaleDB — que é uma extensão do **próprio** Postgres — ou InfluxDB) passaria a valer a pena especificamente para `historico_operacional`, mantendo o resto (auditoria, auth, cadastro) em Postgres comum |

## 3. Leitura dos cenários

- **Até a escala real do domínio (uma usina, poucos reatores), Postgres é a escolha certa e não
  há motivo para trocar.** O volume de dados é pequeno, a necessidade de consistência forte
  (cadeia de auditoria, ciclo de vida do alarme) pesa mais do que qualquer ganho de performance de
  um banco NoSQL.
- **Mesmo escalando 1000×, a resposta não é "trocar de banco"**, é usar os recursos do próprio
  Postgres para esse volume (particionamento, índices, réplicas de leitura) — a wiki arquitetural
  do time já apontou isso: o banco único simplifica a operação, e trocar de tecnologia só por
  volume, sem mudar o padrão de acesso, troca um problema por outro (perder transações, joins e a
  cadeia de auditoria que depende de ordem garantida).
- **Só na escala extrema (série temporal de altíssima frequência, muitas usinas) um banco
  especializado se justificaria** — e mesmo assim, a opção mais natural seria o TimescaleDB
  (extensão do Postgres para séries temporais), não trocar de paradigma inteiro para um NoSQL:
  manteria o schema relacional existente, as mesmas queries SQL e a mesma stack JDBC do
  `mvp/`/`backend/`, mudando só a forma de armazenamento por trás do `historico_operacional`.
- **Para `nucleo.auditoria_evento`:** nunca faria sentido migrar para NoSQL, em escala nenhuma — a
  cadeia de hash exige ordem total e leitura sequencial íntegra, que é exatamente o ponto forte
  de um banco relacional com transações, e o ponto fraco de bancos eventualmente consistentes.

## 4. Conclusão

**Manter Postgres em todas as escalas plausíveis para este domínio.** A única evolução
tecnicamente justificável, e só em escala bem maior que a atual, é adotar TimescaleDB para a
tabela de histórico operacional — continuando com Postgres, sem introduzir um segundo paradigma de
banco no sistema.
