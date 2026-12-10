# 10 — Autenticação/autorização e padrões de API

Atividade do Moodle (07/12): refletir sobre padrões de autenticação/autorização e sobre padrões de
API (vídeos indicados), incluindo a nomenclatura correta para erros de validação em DDD.

## 1. O que o sistema já tem (RF07/RF18/RF08)

- **Autenticação:** login com senha (`backend/.../autenticacao/`), 2º fator por celular (RF18) e
  credencial biométrica — não é só usuário/senha.
- **Autorização por papel (RBAC simples):** cada usuário tem papéis (`OPERADOR_REATOR`,
  `SUPERVISAO_CENTRAL`, `ADMINISTRADOR_SISTEMA`, `GUARDA_ACESSO`), e os controllers já checam
  papel antes de liberar ação (`ReatorController`, `AdministracaoAcessoController`,
  `EmergenciaController`, `LivroTurnoController`) — ex.: só `ADMINISTRADOR_SISTEMA` edita o
  cadastro de reatores (`docs/api-estado-contrato.md`, linha 447).
- **Autorização propagada ao núcleo via sessão, não por confiança cega:** desde a #115,
  `/api/turno/sessao` (núcleo) confirma o dono do cookie *na Central* antes de aceitar o turno —
  só os papéis de `TurnoHandler.PAPEIS_DA_CENTRAL` (`OPERADOR_REATOR`, `SUPERVISAO_CENTRAL`,
  `ADMINISTRADOR_SISTEMA`) assumem operação; um `GUARDA_ACESSO` autenticado não consegue.
- **UC04/RF08 (`AcessoFacade`):** controle de acesso físico simulado por crachá/nível de área,
  independente do RBAC do `backend/` — é um segundo mecanismo de autorização, por nível de
  credencial × nível de área, não por papel de usuário web.

O professor comentou na avaliação de 07/12 que **"só um dos grupos trabalhou com uma estratégia
de autorização"** — pelo que está documentado acima, este time é um dos que já foi além de só
autenticar: há papel, há checagem por papel nos controllers, e há um segundo mecanismo de
autorização física (RF08) independente do primeiro.

## 2. O que falta (gap real, não hipotético)

- **Não existe um ponto único de autorização.** A checagem de papel está espalhada em cada
  controller (`ReatorController`, `EmergenciaController`, etc.), em vez de centralizada — um
  padrão como `@PreAuthorize`/`SecurityFilterChain` do Spring Security unificaria isso, com menos
  risco de esquecer a checagem num endpoint novo.
- **Não há hierarquia de papéis** (ex.: `ADMINISTRADOR_SISTEMA` implicitamente podendo tudo que
  `SUPERVISAO_CENTRAL` pode) — cada controller lista os papéis aceitos manualmente.
- **RF08 e o RBAC do `backend/` são dois sistemas de autorização paralelos**, sem um modelo único
  de "quem pode o quê". Para RP5, vale avaliar se isso deveria convergir (ex.: o nível de
  credencial físico virar só mais um papel) ou se faz sentido mesmo manter separado (acesso físico
  × acesso ao sistema são, de fato, preocupações diferentes).

## 3. Padrões de API já aplicados

- **Facade** (`AlarmeFacade`, `AcessoFacade`, `ReatorFacade`) — ponto único de entrada para cada
  subdomínio, escondendo o EventBus e a persistência de quem consome.
- **Router / Front Controller** (`RoteadorHttp`, #111) — um único handler decide rota, método,
  CORS e erro padrão (404/405/500), em vez de cada rota repetir isso (ver
  `docs/marco2/04-padroes-projeto.md`).
- **Strategy** (`AvaliadorLimiar`/`AvaliadorFaixaSegura`) — a regra de severidade do alarme é
  plugável, não hardcoded no handler HTTP.
- **CORS com credenciais isolado por rota** (`RoteadorHttp.postComCredenciais`, #122) — só a rota
  que precisa de cookie de sessão (`/api/turno/sessao`) libera `Access-Control-Allow-Credentials`;
  as demais continuam com CORS aberto (`*`), não vazando a permissão de credenciais para rotas que
  não precisam.

## 4. Nomenclatura de erro em DDD — o que o sistema usa hoje vs. o que seria correto

Hoje, `mvp/` responde erro genérico como `{"erro": "..."}` (`Json.erro(mensagem)`) com o status
HTTP escolhido manualmente em cada handler (400, 401, 403, 404, 405, 503), sem distinguir a
*natureza* do erro. Pela terminologia DDD (ver conteúdo recebido do professor):

| Termo | Quando se aplica no sistema | Exemplo real |
|---|---|---|
| **Validation Error** | Entrada mal formada antes de chegar à regra de negócio | `FiltroHistorico.FiltroInvalidoException` (`?de=ontem` não é uma data válida) → 400 |
| **Domain Error** | Dado bem formado, mas viola uma regra do domínio | `reconhecerAlarme`/`resolverAlarme` recusando uma transição fora de ordem (`Alarme.reconhecer()` lança `IllegalStateException` se o alarme não está `ATIVO`) |
| **Invariant Violation** | Caso mais específico de Domain Error, dentro de uma entidade/Value Object | `Alarme` exigindo severidade não-nula no construtor; `MedicaoRegistrada` normalizando `reatorId` nulo para o reator principal |
| Unprocessable Entity (422) | Não usado hoje — o sistema usa 400 tanto para erro de formato quanto de regra | Candidato a diferenciar em RP5: 400 para `ValidationError`, 422 para `DomainError` |

**Recomendação para RP5:** não é preciso mudar a mensagem JSON (`{"erro": "..."}` já é suficiente
para o frontend), mas vale diferenciar o *tipo* de exceção internamente (`ValidationError` vs
`DomainError` como classes/hierarquia, em vez de `IllegalArgumentException`/`IllegalStateException`
genéricas) para que o `RoteadorHttp` possa mapear cada tipo para o status HTTP certo
automaticamente, em vez de cada handler decidir "na mão" se um erro é 400, 422 ou 409.
