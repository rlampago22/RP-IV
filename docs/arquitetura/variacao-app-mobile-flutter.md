# Variação arquitetural — app mobile (Flutter) a partir do `CanalCelular`

> **Status:** exploração (pedido do professor em 23/11, "não essencial"). Documento, não entrega
> funcional. Nada aqui entra no MoSCoW sem atualizar `docs/marco1/02-priorizacao-moscow.md`.

## Ponto de partida (o que já existe)

| Peça | Onde | Papel hoje |
|------|------|------------|
| `CanalCelular` | `backend/.../autenticacao/CanalCelular.java` | Porta de saída do RF18: `enviar(Desafio)`. Isola a regra do 2º fator do meio de entrega |
| `CelularSimulado` | `backend/.../autenticacao/CelularSimulado.java` | Única implementação: guarda os desafios em memória para a tela `/celular` do front |
| `EventoPushController` | `backend/.../eventos/EventoPushController.java` | `POST /api/eventos/publicar` recebe do núcleo só os eventos **críticos**; `GET /api/eventos` repassa por SSE ao navegador |

Ou seja, o backend já tem as duas metades de um app mobile: uma **porta** para falar com o
celular (hoje só 2FA) e um **fluxo de eventos críticos** (hoje só para o navegador). Falta ligar
as duas a um dispositivo real.

## Proposta

```text
núcleo (mvp/, EDA)
   │ evento crítico (já existe: EncaminhadorEventosSpring)
   ▼
Central Spring (8081)
   ├─ SegundoFatorService ──► CanalCelular ──┐
   └─ EventoPushController ─► AlertaBroadcast ┤   (nova porta, mesma ideia)
                                              ▼
                               CanalPushProvedor (FCM/APNs)  ◄── implementação nova
                                              │
                                              ▼
                                   App Flutter do funcionário
                                   (aprovar 2FA · receber alerta crítico)
```

1. **Registro de telefone.** Tabela nova (ex.: `auth.dispositivo`: usuário, token de push,
   plataforma, criado/revogado em). O app, depois do login, chama `POST /api/dispositivos` com o
   token do FCM. Revogar = marcar `revogado_em`, sem apagar (mesma regra de não-exclusão dos
   reatores e da trilha RNF03).
2. **2FA no celular real.** `CanalPushProvedor implements CanalCelular` busca o(s) token(s) do
   usuário do desafio e envia um push com dados (id do desafio, expiração). O app mostra
   Aprovar/Recusar e responde nos endpoints que a tela `/celular` já usa. Trocar
   `CelularSimulado` por essa classe é só mudar qual `@Component` fica ativo (perfil Spring),
   como o próprio javadoc dele já prevê.
3. **Broadcast de alerta crítico.** Uma porta irmã, `AlertaBroadcast.difundir(EventoCritico)`,
   chamada pelo `EventoPushController` além do SSE. A implementação manda o push para os
   dispositivos dos perfis que devem ser acordados (ex.: Operador e Supervisor). Cada envio vai
   para a trilha de auditoria (`ALERTA_PUSH_ENVIADO:…`).

## Por que encaixa na arquitetura

- **EDA preservada:** o núcleo continua publicando eventos sem saber que existe celular; a
  decisão de difundir fica na borda (Central).
- **Portas e adaptadores:** a regra (2FA, classificação de crítico) não muda; só entram
  adaptadores novos atrás de interfaces que já existem ou que seguem o mesmo molde.
- **Simulado continua útil:** em demonstração e testes, `CelularSimulado` segue como
  implementação padrão; o provedor real liga por perfil/configuração.

## Riscos e questões em aberto

- **Dependência externa:** FCM/APNs exigem conta e credenciais de provedor; fora do escopo de
  uma disciplina, e o push não tem garantia de entrega — alerta crítico **não pode depender só
  dele** (o painel SCADA e a sirene local continuam sendo o canal primário).
- **Dados pessoais:** token de dispositivo e telefone são dado pessoal (LGPD): consentimento,
  revogação e retenção precisam estar definidos.
- **Segurança do 2FA:** aprovar no celular exige vincular o dispositivo com o próprio 2º fator
  na primeira vez, senão o registro vira o elo fraco.
- **Esforço:** app Flutter + backend de registro + provedor é trabalho de várias semanas; por
  isso fica como variação documentada, não como item desta entrega.
