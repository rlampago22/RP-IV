# Entrega Final de RP4 — plano (prazo 15/12)

**Fontes:** atividade do Moodle "Incrementar a Apresentação com Topologias
Arquiteturais para Ilustrar a Implantação da Solução Proposta" (aberta
07/12, vence 15/12) + reunião de avaliação individual com o professor em
07/12 (áudio transcrito).

## 1. O que o Moodle pede (entrega 15/12, vídeo de até 30 min)

| # | Item | O que fazer | Entregue em |
|---|---|---|---|
| a | Custo de hospedagem em nuvem | Pesquisar e comparar (GCS, AWS, Hetzner Object Storage, DigitalOcean Spaces, Azure, Vercel, …); anotar os motivos da escolha, custo incluído | [`06-pesquisa-hosting-nuvem.md`](06-pesquisa-hosting-nuvem.md) |
| b | Topologia arquitetural (nível TechLead) | Diagrama de implantação mostrando onde cada peça roda (núcleo `mvp/`, `backend/`, `frontend/`, Postgres) no provedor escolhido | [`07-topologia-arquitetural.md`](07-topologia-arquitetural.md) |
| c | Reflexão sobre microsserviços | Assistir o vídeo indicado (DDD + armadilha de microsserviços); concluir se faz sentido migrar ou não, e por quê | [`08-reflexao-microsservicos.md`](08-reflexao-microsservicos.md) |
| d | Reavaliação do banco de dados | Assistir o vídeo, baixar a planilha do Miro, rodar cenários de escala (usuários/registros) com uma LLM, anexar o resultado | [`09-reavaliacao-banco-dados.md`](09-reavaliacao-banco-dados.md) (planilha do Miro não acessível nesta sessão — ver ressalva no doc) |
| e | Autenticação/autorização | Refletir sobre os padrões já usados (RF07/RF18, papéis) e o que falta documentar sobre níveis de acesso | [`10-auth-authz-e-padroes-api.md`](10-auth-authz-e-padroes-api.md) |
| f | Padrões de API | Assistir os vídeos indicados; documentar os padrões já usados (Facade, Router/Front-Controller) e a nomenclatura de erro (`ValidationError` vs `DomainError` vs `Invariant Violation`) | [`10-auth-authz-e-padroes-api.md`](10-auth-authz-e-padroes-api.md) |

## 2. O que o professor pediu na reunião de 07/12 (avaliação individual)

- **Trade-offs antes/depois** de cada padrão aplicado nas refatorações
  (Facade, Strategy/severidade, MVC/MVP, Router/Front-Controller, trigger de
  banco) — é o que ele chamou de "a análise que vocês levam pra entrevista
  de emprego". Fonte principal: `docs/marco2/04-padroes-projeto.md`.
- **Demonstração do sistema** (funcionalidades-chave).
- **Tabela MoSCoW** na apresentação, mostrando o que está concluído e o que
  ficou faltando (ele pediu explicitamente essa tabela).
- **~5 minutos de perspectivas de melhoria** para RP5, refletindo sobre os
  5 pontos acima (hosting, topologia, microsserviços, banco, auth) — **é só
  reflexão, ele disse explicitamente que não precisa implementar nada
  agora.**
- **Nomenclatura da arquitetura confirmada pelo professor:** continua EDA
  (orientada a eventos) + multicamadas, e o conjunto é um **monolito
  modular** — não precisa redebater isso na apresentação, só usar esses
  termos.
- **Ele pediu para aparecer o gráfico de rede do Git** (as "bolinhas de
  integração") na apresentação — GitHub → Insights → Network graph, ou
  `git log --graph --all --oneline` localmente.
- **Já aprovado e demonstrado nessa reunião** (não precisa refazer): rename
  retirar→desativar (Álvaro), severidade real atenção/crítico (José,
  confirmou que os limites são configuráveis via cadastro de reator, não
  hardcoded), refatoração MVC/MVP com Facade (Bernardo).

## 3. Lacunas reais que ainda faltam (conferido em `docs/marco1/02-priorizacao-moscow.md`, v2.3)

- **RF05** — alarme só em memória; falta tabela própria (ex.: `nucleo.alarme`).
- **RF08** — `RegistroAcesso` só em memória; falta tabela própria (ex.:
  `nucleo.registro_acesso`).
- **RNF09** (recuperar after restart) — parcial, fecha junto com RF05/RF08.
- Essas duas ainda estão como "Pendente, aguardando decisão do grupo"
  desde a proposta do Álvaro na v2.3: fechar via banco, ou documentar como
  "coberto só pela auditoria". Com 6 dias até a entrega, pode ser mais
  realista **documentar a decisão** na tabela MoSCoW da apresentação do que
  tentar implementar as 2 tabelas agora — mas é decisão do time.

## 4. Divisão proposta (6 dias, 09/12 → 15/12)

| Pessoa | Tarefa |
|---|---|
| **Bruno** | Pesquisa de hosting (custo + justificativa) + diagrama de topologia (TechLead) mostrando núcleo/backend/frontend/Postgres no provedor escolhido |
| **Marcus** | Reflexão sobre microsserviços (vídeo indicado) — concluir se o monolito modular atual deveria migrar, e por quê (ligar à fala do professor sobre "monolith first") |
| **José** | Padrões de API (vídeos) + nomenclatura de erro DDD — estender `docs/marco2/04-padroes-projeto.md` com isso, já que é o dono do documento |
| **Álvaro** | Tabela MoSCoW para a apresentação (concluído vs pendente, resolvendo a decisão do RF05/RF08) + reflexão de autenticação/autorização |
| **Bernardo (eu)** | Exercício de reavaliação do banco (planilha + cenários de escala via LLM) + montar a seção de trade-offs antes/depois para o vídeo (a partir de `docs/marco2/04-padroes-projeto.md`) + gráfico de rede do Git para a demo |

## 5. Estrutura sugerida do vídeo final (até 30 min)

1. Arquitetura (EDA + monolito modular, multicamadas — terminologia já
   confirmada pelo professor).
2. Demonstração do sistema (tempo real, alarmes com severidade,
   contingência, histórico, auditoria, cadastro de reator, 2FA).
3. Trade-offs antes/depois dos padrões aplicados.
4. Tabela MoSCoW + gráfico de rede do Git.
5. ~5 min de perspectivas para RP5 (os 5 pontos do Moodle).

## 6. Próximos passos

- ~~Confirmar esta divisão com o time e abrir as issues~~ — decisão do
  Bernardo (09/12): resolver sozinho em vez de dividir por issue, dado o
  prazo apertado.
- ~~Decidir RF05/RF08~~ — fechados via #122 (ver seção 3, atualizada:
  RF05/RF08/RNF09 agora **Cumprem** no MoSCoW).
- ~~Pesquisas do item 1 (a–f)~~ — feitas, ver tabela acima.
- Falta: gravar o vídeo final com a estrutura da seção 5, usando estes
  documentos como roteiro.
