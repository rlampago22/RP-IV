# 11 — Roteiro do vídeo final de RP4

Base: estrutura definida em `05-entrega-final-rp4.md` (seção 5) e o pedido do professor na
avaliação de 07/12 (trade-offs antes/depois, demo, tabela MoSCoW, ~5 min de perspectivas para RP5).
Tempo total alvo: ~25–30 min. Serve de roteiro de fala **e** de guia para montar os slides.

Cada bloco tem: tempo alvo, quem fala (sugestão, por área de domínio), o que aparece no slide, e o
texto-base da fala (não precisa ser lido palavra por palavra, é o fio condutor).

---

## Slide 1 — Abertura (30 s) · Bernardo

**No slide:** título "Controle de Usina Nuclear — RP4", nomes da equipe, logo/ícone de reator.

**Fala:** "Este é o sistema de Controle de Usina Nuclear, desenvolvido pela nossa equipe para a
disciplina de Resolução de Problemas IV. Vamos apresentar a arquitetura, uma demonstração do
sistema funcionando, a evolução dos padrões de projeto aplicados, o que está concluído segundo o
MoSCoW, e nossas perspectivas de melhoria para RP5."

---

## Slide 2 — Arquitetura (2 min) · Bernardo

**No slide:** diagrama de `07-topologia-arquitetural.md` (o Mermaid, exportado como imagem) +
rótulo "EDA + multicamadas = monolito modular".

**Fala:** "A arquitetura é orientada a eventos (EDA) no núcleo e na supervisão, estruturada em
multicamadas no backend de autenticação. O professor confirmou na nossa última avaliação que,
no conjunto, isso é um **monolito modular** — bem estruturado em código, mas ainda não dividido em
microsserviços. São dois processos Java: o núcleo (`mvp/`), que simula os reatores e expõe sua
própria API HTTP, e a Central (`backend/`, Spring Boot), responsável por autenticação, papéis e
2º fator. Os dois compartilham um banco Postgres, cada um com seu schema."

---

## Slide 3 — Demonstração do sistema (6–8 min) · quem puder gravar a tela

**No slide:** só um título "Demonstração" — o resto é tela cheia do sistema rodando.

**Roteiro da demo (ordem sugerida):**

1. Login na Central (8081) com 2º fator (RF18).
2. Abrir a Central de Supervisão (`SistemaMvpUI`) — tempo real ligado, os 5 reatores simulando.
3. Disparar cenário de observação (328 °C) → alarme `ATENÇÃO` aparece (não mais `CRÍTICA` direto,
   fix do feedback de 07/12).
4. Reconhecer o alarme, depois disparar cenário crítico (372 °C) → alarme `CRÍTICA`, reconhecer e
   resolver — mostrar o ciclo ATIVO → RECONHECIDO → RESOLVIDO completo.
5. Abrir a tela Reatores na Central → **Desativar** um reator (rename de "Retirar", aprovado pelo
   professor em 07/12) e mostrar que ele some da simulação sem apagar histórico.
6. Abrir o Histórico → livro de turno e relatório do dia (issue #115, PR recém-integrada).
7. `GET /api/auditoria/integridade` → mostrar a verificação da cadeia SHA-256.
8. (Se der tempo) Protocolo de contingência: ativar na Central, mostrar o núcleo pausando e o
   acesso físico (RF08) sendo bloqueado automaticamente.

---

## Slide 4 — Trade-offs antes/depois dos padrões (5–6 min) · José (dono do doc de padrões)

**No slide:** tabela de `docs/marco2/04-padroes-projeto.md` — antes/depois de cada refatoração.

**Fala (por padrão, um bullet cada):**

- **Facade** (`AlarmeFacade`, `ReatorFacade`, `RegistroAuditoria`) — "antes, cada caller mexia
  direto nas regras de alarme/reator; agora um único ponto de entrada esconde o EventBus e a
  persistência."
- **Strategy** (`AvaliadorLimiar`/`AvaliadorFaixaSegura`) — "a severidade do alarme (atenção vs.
  crítica) virou plugável, em vez de hardcoded. Isso que resolveu o problema que o professor
  apontou em 07/12: todo alarme saía como crítico, sem respeitar a faixa de atenção."
- **Router / Front Controller** (`RoteadorHttp`, #111) — "antes, `ApiEstadoHttpServer` tinha mais
  de 680 linhas com CORS e checagem de método repetidos em cada rota. Agora um único roteador
  decide isso, e cada recurso (`EstadoHandler`, `AlarmeHandler`, etc.) só cuida da sua regra."
- **MVC/MVP** (`SistemaMvpUI`, #112) — "a tela do operador tinha 1.179 linhas misturando UI e
  regra de negócio. Virou 265 linhas de UI + um `ControladorCentral` que isola a lógica, mais 6
  componentes visuais reutilizáveis."
- **Persistência do alarme e do acesso** (`RegistroAlarme`/`RegistroAcessoRepositorio`, #122) —
  "os dois últimos itens Must do MoSCoW que ainda estavam só em memória agora sobrevivem a um
  reinício do processo, com o mesmo padrão que já usávamos para histórico e auditoria."

---

## Slide 5 — Tabela MoSCoW (3 min) · Álvaro (dono do MoSCoW)

**No slide:** tabela de `docs/marco1/02-priorizacao-moscow.md`, seção "Critérios de aceite de
persistência em banco" — todas as linhas agora **Cumpre**.

**Fala:** "Todos os itens Must do MoSCoW, incluindo os critérios de persistência em banco exigidos
pelo professor em 16/11, estão fechados — os dois últimos (RF05, alarme; RF08, registro de acesso)
fecharam nesta última semana. [Se houver Should/Could pendente, citar aqui.]"

---

## Slide 6 — Organização do time (1–2 min) · Bernardo

**No slide:** print do gráfico de rede do Git (GitHub → repositório → aba Insights → Network
graph, ou `git log --graph --all --oneline` localmente) — o professor pediu para ver essa
visualização especificamente na avaliação de 07/12.

**Fala:** "Nossa organização: branch `main` limpa só para a entrega final, `desenvolvimento` como
integração, e uma branch individual por pessoa. Cada semana, dividimos o feedback do professor em
issues, uma por integrante, e eu integrava o trabalho de todos em `desenvolvimento` antes de
atualizar as branches individuais de novo."

---

## Slide 7–11 — Perspectivas para RP5 (~5 min, um slide por ponto) · dividir entre os 5

Os 5 pontos que o professor trouxe no Moodle (07/12) — **reflexão, não implementação**:

1. **Hospedagem em nuvem** (`06-pesquisa-hosting-nuvem.md`) — Hetzner para os processos Java +
   Postgres, frontend estático à parte; custo foi o critério decisivo.
2. **Topologia arquitetural** (`07-topologia-arquitetural.md`) — diagrama de implantação já
   pronto, mostrado no slide 2.
3. **Microsserviços** (`08-reflexao-microsservicos.md`) — não migrar agora (monolito modular
   confirmado); caminho natural seria "monolith first", como o próprio professor sugeriu.
4. **Banco de dados** (`09-reavaliacao-banco-dados.md`) — Postgres continua certo em qualquer
   escala plausível do domínio; só em escala extrema valeria TimescaleDB (extensão do próprio
   Postgres) para o histórico operacional.
5. **Autenticação/autorização e padrões de API** (`10-auth-authz-e-padroes-api.md`) — já tem RBAC
   por papel + um segundo mecanismo de autorização física (RF08); falta centralizar a checagem de
   papel num único ponto, em vez de espalhada pelos controllers.

---

## Slide 12 — Fechamento (30 s) · Bernardo

**No slide:** "Obrigado" + nomes da equipe.

**Fala:** "Isso fecha a nossa entrega de RP4. Ficamos à disposição para dúvidas, e seguimos para
RP5 com o sistema bem estruturado para evoluir — manutenção evolutiva, não reescrita."

---

## Checklist antes de gravar

- [ ] Exportar o diagrama do slide 2 como imagem (Mermaid → PNG/SVG).
- [ ] Tirar o print do gráfico de rede do Git (slide 6) **antes** de gravar (ele muda a cada push).
- [ ] Confirmar com o time quem fala em cada slide 7–11 (um ponto cada, ~1 min por pessoa).
- [ ] Testar a demo (slide 3) uma vez sem gravar, para garantir que os cenários ainda disparam como
  esperado depois das mudanças desta semana (severidade real, persistência de alarme/acesso).
