# Entrega semanal — Marcus Querol

- **Semana / sprint:** Marco 2, refatoração dos arquivos grandes (2026-11-23)
- **Issue:** [#111](https://github.com/rlampago22/RP-IV/issues/111) — Refatorar `ApiEstadoHttpServer` (Router/Front-Controller)
- **Branch:** `marcus`
- **Trilha:** API do núcleo (`mvp/apiestado`), padrões de projeto

## 1. O que foi feito

- Executei a metade de `ApiEstadoHttpServer.java` do plano de refatoração que o José desenhou em
  `docs/marco2/04-padroes-projeto.md` (seção 5).
- **Front Controller:** `apiestado/http/RoteadorHttp` passou a ser o único `HttpHandler` do servidor. Ele faz,
  num lugar só, o que antes cada um dos 13 `tratarXxx` repetia: CORS, preflight `OPTIONS`, 405 para método
  errado e 404 para rota desconhecida. Também passou a responder 500 em JSON se uma rota falhar, em vez de
  derrubar a conexão.
- **Um handler por recurso:** `EstadoHandler`, `CenarioHandler`, `AlarmeHandler`, `HistoricoHandler`,
  `AcessoHandler`, `AuditoriaHandler` e `TurnoHandler`. Cada um registra as próprias rotas (`RecursoHttp`).
- **Parsing e JSON separados da regra:** `Requisicao` e `ParametrosHttp` (query e corpo),
  `ParametrosHistorico` (filtro do histórico), `AcessoJson`, `AuditoriaJson`, `TurnoJson` e `http/Json`.
- **Contingência:** a resposta 423 foi para `BloqueioContingencia`, usada pelos handlers de estado e de cenário.
- `ApiEstadoHttpServer` caiu de **682 para 107 linhas** e virou só a montagem: cria os handlers, registra no
  roteador e liga o servidor.
- Documentação: seções 5 e 6 de `docs/marco2/04-padroes-projeto.md` (o que foi feito e números de linha
  atualizados) e os erros comuns das rotas em `docs/api-estado-contrato.md`.

## 2. Como foi feito

- Antes de mexer, rodei as 10 suítes do núcleo para ter a linha de base (todas passando).
- A API pública do `ApiEstadoHttpServer` não mudou (construtores, `registrarReatores`, `atualizarReatores`,
  `iniciar`, `parar`), então `ApiEstadoMain` e os testes que sobem o servidor não precisaram de alteração.
- Rotas, códigos HTTP e corpos JSON das respostas de sucesso ficaram iguais; o `/api/estado` (contrato do front)
  não mudou.
- Diferenças pequenas e intencionais, só em casos de erro: as mensagens de 404 ficaram iguais para todas as rotas
  (`rota nao encontrada`); erro em textos com aspas agora é escapado em vez de cortado; barra final no caminho
  é aceita; exceção inesperada vira 500. Nenhum código do front ou do backend usava as mensagens antigas.
- Nova suíte `TestesRoteadorHttp` (13 verificações) cobrindo o que foi centralizado, incluindo o roteador
  testado sozinho, sem o domínio.

## 3. Como será aplicado

- Uma rota nova entra como um método no handler do recurso e uma linha em `registrarRotas`, sem repetir CORS
  nem validação de método.
- A outra metade do plano (`SistemaMvpUI`, MVC) é a issue #112 do Bernardo.

## 4. O que foi entregue (DoD)

- [x] Suítes do núcleo (`mvp`): **11/11** com sucesso (as 10 anteriores + `TestesRoteadorHttp`), rodadas numa
  pasta temporária para não escrever nos dados reais
- [x] `TestesRoteadorHttp` incluída no `mvp/executar-mvp.ps1 -Testar`
- [x] Contrato `/api/estado`, fachadas (`AlarmeFacade`, `ReatorFacade`, `AcessoFacade`), ciclo do alarme,
  cadeia de auditoria e modo de contingência preservados (cobertos pelas suítes existentes)
- [x] Números de linha atualizados em `docs/marco2/04-padroes-projeto.md`
- [x] Build do `frontend/` (`npm run build`) passando (nenhum arquivo do front foi alterado)
