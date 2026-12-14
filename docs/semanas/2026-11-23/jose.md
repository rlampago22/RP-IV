# Entrega semanal - José Guilherme Monteiro

- **Semana / sprint:** 23/11/2026
- **Issue:** [#110](https://github.com/rlampago22/RP-IV/issues/110)
- **Branch:** `jose`
- **Trilha:** Alarmes / Strategy / severidade configurável por domínio

## 1. O que foi feito

- Propaguei os limites de atenção configurados por sensor em `MedicaoRegistrada`.
- Evoluí a avaliação por Strategy para distinguir leituras normais, `ATENCAO` e
  `CRITICA`, sem fixar nomes de sensores ou limites nucleares na regra.
- Adicionei a severidade à entidade `Alarme`, mantendo-a separada de `Status`
  (`ATIVO`, `RECONHECIDO`, `RESOLVIDO`).
- Preservei a ocorrência única por sensor: um alarme em `ATENCAO` pode escalar
  para `CRITICA` sem criar um segundo alarme.
- Ajustei a derivação do estado da API e o push para que apenas alarmes críticos
  sejam enviados imediatamente; alarmes de atenção continuam disponíveis no
  polling.
- Registrei a evolução da Strategy em
  [`docs/marco2/04-padroes-projeto.md`](../../marco2/04-padroes-projeto.md) e
  resumi a entrega em [`docs/semanas/STATUS.md`](../STATUS.md).

## 2. Como foi feito

- `ReatorFacade` copia os limites seguros e de atenção do sensor para
  `MedicaoRegistrada`.
- `AvaliadorLimiar` mantém o ponto de extensão Strategy; `AvaliadorFaixaSegura`
  classifica a leitura usando somente os limites recebidos no evento.
- `AlarmeFacade` coordena a avaliação e delega à `AlarmeFactory` a criação da
  entidade com sua severidade.
- `AlarmeEmitido` propaga a severidade pelo EventBus. `EstadoAgregador` atualiza
  o snapshot sem alterar o ciclo de vida quando a ocorrência escala.
- Não houve alteração no frontend: o contrato da API fornece o estado derivado
  para a UI existente.

## 3. Como será aplicado

- O fluxo EDA permanece `ReatorFacade` → `MedicaoRegistrada` → `AlarmeFacade` →
  `AlarmeEmitido` → assinantes de estado, auditoria e push.
- Leitura dentro da faixa de atenção não gera alarme; fora da faixa de atenção,
  mas dentro dos limites seguros, gera `ATENCAO`; fora dos limites seguros gera
  `CRITICA`.
- O status do reator e o push crítico refletem a severidade, enquanto
  reconhecimento e resolução continuam usando o `Status` de ciclo de vida do
  alarme.

## 4. O que foi entregue (DoD)

- [x] Código do domínio em `mvp/`.
- [ ] Código front em `frontend/` — fora do escopo desta issue.
- [x] Evidência: `powershell -NoProfile -ExecutionPolicy Bypass -File .\mvp\executar-mvp.ps1 -Testar` — suíte completa aprovada.
- [ ] PR para `desenvolvimento` — pendente.

## 5. Bloqueios

- Nenhum bloqueio técnico. A entrega está na branch `jose`; falta revisão e PR
  para `desenvolvimento`.

## 6. Próxima semana

- Abrir PR da branch `jose` para `desenvolvimento` e validar a integração.
