# Semana 23/11 — Bernardo Dorneles

**Contexto:** reunião do grupo com o professor em 23/11. Ele revisou a
entrega da semana (histórico/auditoria/cadastro de reator em banco,
documentação de padrões de projeto) e deixou 5 pontos de feedback para a
próxima semana: (1) um trigger real de banco de dados para eventos
críticos, não só o encaminhamento via EventBus/HTTP que já existe; (2)
renomear "retirar" reator para "Desativar", já que o comportamento já é de
desativação suave (preserva histórico); (3) tornar severidade/protocolo
configuráveis por domínio em vez de hardcoded ao cenário nuclear; (4)
continuar a refatoração dos arquivos grandes (`SistemaMvpUI.java`,
`ApiEstadoHttpServer.java`) já mapeada em `docs/marco2/04-padroes-projeto.md`;
(5) — como exploração opcional, o próprio professor disse não ser essencial —
avaliar um app mobile (Flutter) para notificação de alertas críticos.

Antes de dividir as tarefas, levantei o estado real do código para cada um
dos 5 pontos (arquivos, linhas, o que já existe pronto) para que cada issue
aponte para o código de verdade em vez de pedir algo genérico.

## Divisão de tarefas da semana (5 integrantes)

- **Bruno** — trigger real de banco (Postgres) para a contingência,
  substituindo o polling de 1s do `SincronizadorContingencia` por um
  `CREATE TRIGGER`/`pg_notify` que dispara o push já existente
  (`EncaminhadorEventosSpring` → `EventoPushController`/SSE). Precisa
  também atualizar `docs/api-estado-contrato.md` (hoje documenta
  explicitamente que não há trigger de banco).
- **Álvaro** — renomear "retirar"/"retirado" para "Desativar"/"Desativado"
  em todas as camadas (backend, núcleo, frontend) — é rename de
  terminologia, o comportamento (soft-deactivate, histórico preservado,
  R-01 protegido) já está correto. Como exploração secundária e opcional,
  uma nota curta de arquitetura sobre um futuro app mobile (Flutter) para
  alertas críticos, a partir do ponto de extensão já existente
  (`CanalCelular`).
- **José** — severidade configurável por domínio: estender o Strategy
  `AvaliadorLimiar` para usar as faixas de atenção (`atencao_minima`/
  `atencao_maxima`) que já estão salvas no banco mas hoje são ignoradas na
  avaliação de alarme, substituindo a severidade hardcoded `"CRITICA"` por
  um grau real. Atualizar `docs/marco2/04-padroes-projeto.md` de acordo.
- **Marcus** — executar a metade do `ApiEstadoHttpServer.java` do plano de
  refatoração que o José já desenhou (Router/Front-Controller por
  recurso), preservando o contrato `/api/estado` e as suítes de teste.
- **Bernardo (eu)** — a outra metade do item 4: refatorar
  `SistemaMvpUI.java` para um formato mais MVC (`ControladorCentral` +
  componentes Swing separados), mesmos invariantes do doc de padrões.

## Referência

Issues criadas para os 5 integrantes a partir desta divisão; estilo e
convenções seguem `docs/semanas/2026-11-16/bernardo.md` e as issues
#96–#100 e #107.

## Fechamento (07/12) — issue #112 entregue, semana integrada

- **Minha entrega (#112):** `SistemaMvpUI.java` saiu de 1179 para 265
  linhas. Extraído um `ControladorCentral` (`app/ui/ControladorCentral.java`)
  que concentra o `EventBus` e as fachadas (`AlarmeFacade`/`ReatorFacade`/
  `RegistroAuditoria`) — nenhuma regra de domínio mora mais na UI. A tela foi
  dividida em 4 componentes Swing por responsabilidade (`Cabecalho`,
  `PainelTelemetria`, `PainelEventosAlarmes`, `BarraAcoes`) mais um design
  system compartilhado (`EstiloScada`/`ComponentesScada`), seguindo o plano
  que o José já tinha desenhado em `docs/marco2/04-padroes-projeto.md`
  (o mesmo padrão MVC/MVP usado por Composition no React e que o Marcus já
  aplicou ao `ApiEstadoHttpServer` na #111, com Router/Front-Controller).
  Compilado o `mvp/` inteiro e rodadas as 11 suítes de teste do núcleo —
  todas passando (nenhuma cobre a UI Swing diretamente, mas todas exercitam
  as fachadas que o `ControladorCentral` agora encapsula). Não foi possível
  abrir a janela Swing neste ambiente sem display; fica para o teste manual
  (`mvp/abrir-sistema.ps1`). Mesclado via
  [PR #119](https://github.com/rlampago22/RP-IV/pull/119) em
  `desenvolvimento`; issue [#112](https://github.com/rlampago22/RP-IV/issues/112)
  fechada.
- **Auditoria da semana:** conferido que as entregas dos outros 4 integrantes
  também chegaram em `desenvolvimento` — Bruno (trigger real de banco via
  [PR #116](https://github.com/rlampago22/RP-IV/pull/116), issue #108),
  Álvaro (rename retirar→desativar via
  [PR #118](https://github.com/rlampago22/RP-IV/pull/118), issue #109),
  José (severidade configurável via
  [PR #113](https://github.com/rlampago22/RP-IV/pull/113), issue #110) e
  Marcus (refatoração do `ApiEstadoHttpServer` via
  [PR #114](https://github.com/rlampago22/RP-IV/pull/114), issue #111).
  Todas as 5 issues da semana (#108–#112) estão fechadas.

### O que apresentar ao professor desta semana

- A refatoração MVC/MVP do `SistemaMvpUI` (antes/depois: 1179 → 265 linhas,
  extração de `ControladorCentral` + 4 painéis), espelhando o Router/Handlers
  que o Marcus já tinha feito na API — os dois juntos cobrem o pedido do
  professor de "continuar a refatoração dos arquivos grandes".
- O trade-off da extração: nenhuma regra de negócio mudou, só a organização
  — o ganho é testabilidade/clareza (o controlador não depende de Swing) e
  menos acoplamento entre os painéis visuais.
- Que a semana fechou os 5 pontos de feedback do professor de 23/11 (trigger
  de banco, rename desativar, severidade configurável, as duas metades da
  refatoração) com todas as issues mescladas e fechadas.
