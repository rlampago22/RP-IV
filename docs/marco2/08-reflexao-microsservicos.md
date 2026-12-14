# 08 — Reflexão sobre microsserviços

Atividade do Moodle (07/12): refletir se o sistema deveria migrar para uma arquitetura de
microsserviços. O professor foi explícito na avaliação de 07/12: **"não precisa fazer nada para
agora, é só uma reflexão"** — e também classificou o sistema atual como **monolito modular**
(EDA + multicamadas), confirmando que essa nomenclatura está correta e não deve ser rediscutida.

## O que o sistema é hoje

- Dois processos Java (`mvp/` e `backend/`), cada um com responsabilidade clara, comunicando por
  HTTP interno — não é um único processo monolítico, mas também não são serviços
  independentemente deployáveis/escaláveis no sentido de microsserviços (compartilham o mesmo
  banco, o mesmo ciclo de deploy, e um depende diretamente do outro para funcionar).
- Um único "tenant": uma usina, 5 reatores fixos, sem múltiplos clientes/organizações.
- Sem pico de tráfego real: o professor mesmo disse "não é um sistema com múltiplos usuários".

## Por que microsserviços **não** fariam sentido agora

1. **Não há fronteira de domínio que justifique separar em serviços.** Núcleo (EDA, alarmes,
   histórico) e Central (auth, papéis) já são dois processos — a "próxima fronteira" óbvia
   (ex.: separar alarmes do histórico em serviços distintos) cortaria o EventBus ao meio sem
   ganho nenhum: os dois vivem do mesmo barramento de eventos e do mesmo ciclo de vida.
2. **Microsserviços resolvem problema de escala de time e de deploy independente**, não problema
   de arquitetura em si. Uma equipe de 5 pessoas em um projeto acadêmico de um semestre não tem
   esse problema — o contrário, aliás: mais serviços = mais complexidade operacional
   (orquestração, descoberta de serviço, observabilidade distribuída) para um ganho que ninguém
   vai usar.
3. **Complexidade e custo sobem mais rápido que o benefício.** Cada serviço novo é: um banco (ou
   schema) a sincronizar, uma rede a proteger, um deploy a coordenar, uma falha a isolar (circuit
   breaker, retry, timeout). Nada disso é necessário quando o sistema inteiro cabe numa VM de
   2 vCPU/4 GB (ver `06-pesquisa-hosting-nuvem.md`).
4. **O vídeo indicado (DDD vs. a "armadilha" de microsserviços) é direto sobre isso:** separar
   serviços sem ter mapeado os *bounded contexts* reais do domínio (DDD) resulta em serviços
   acoplados por dados compartilhados — pior do que o monolito modular, porque agora a dependência
   está escondida atrás de uma rede. O sistema atual não tem bounded contexts maduros o bastante
   para essa separação valer a pena ainda.

## Quando microsserviços passariam a fazer sentido (caminho para RP5+)

O professor citou a estratégia certa: **"monolith first"** — programar primeiro bem estruturado
(o que já foi feito: EDA + multicamadas, Facade, Router/Front-Controller, Strategy), e só depois
considerar distribuir em serviços **se e quando** aparecer um motivo real, por exemplo:

- Múltiplas usinas/tenants precisando de isolamento de dados e de escala independente.
- Um dos módulos (ex.: processamento de alarmes, ou um futuro serviço de notificação
  mobile/Flutter, ver `docs/arquitetura/variacao-app-mobile-flutter.md`) com um perfil de carga
  muito diferente do resto, justificando escalar só ele.
- Times diferentes precisando fazer deploy de partes diferentes do sistema sem coordenar um com
  o outro.

Até lá, a recomendação é **manter o monolito modular**, eventualmente evoluindo para múltiplos
processos mais finos dentro da mesma VM (o que já é o caso: `mvp/` e `backend/` já são dois
processos) antes de dar o salto para microsserviços de verdade com infraestrutura própria.
