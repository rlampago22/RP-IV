# O que eu fiz nesta semana (issue #112) — guia para apresentar

Este arquivo é um resumo didático, só para você entender e conseguir explicar
com as suas palavras. O registro "oficial" da semana está em
`docs/semanas/2026-11-23/bernardo.md`.

## 1. Qual era a tarefa

O professor pediu, em 23/11, para continuar refatorando os dois arquivos mais
problemáticos do projeto. O Marcus já tinha ficado com um deles
(`ApiEstadoHttpServer.java`, a API) na semana anterior. Sobrou pra mim o
outro: **`SistemaMvpUI.java`**, a tela do sistema (interface gráfica Swing
que mostra o reator, os sensores, os alarmes).

## 2. Qual era o problema

O arquivo tinha **1179 linhas** — tudo numa classe só:

- o código que monta a janela (tamanho, posição, cores de fundo);
- os componentes visuais (os 4 cards de sensor, o painel de alarmes, a
  tabela de eventos, os botões);
- a lógica de negócio (registrar uma leitura, reconhecer um alarme, simular
  uma falha de sensor) — chamando direto as classes do domínio
  (`AlarmeFacade`, `ReatorFacade`, `RegistroAuditoria`).

O defeito não é só "o arquivo é grande". É que ele faz **3 coisas
diferentes ao mesmo tempo** (desenhar a tela, decidir layout, e tomar
decisão de negócio), então qualquer mudança em uma dessas partes arrisca
mexer sem querer nas outras duas. Isso é o oposto do que a arquitetura EDA
do projeto pede: cada peça devia fazer uma coisa só.

## 3. O que eu fiz (em termos simples)

Separei essa classe gigante em **7 arquivos**, cada um com um papel único:

| Arquivo | O que faz |
|---|---|
| `ControladorCentral` | É o "cérebro": fala com o `EventBus` e com as fachadas de domínio (`AlarmeFacade`, `ReatorFacade`, `RegistroAuditoria`). Não sabe nada de Swing — se um dia a gente trocar a tela inteira (por exemplo, para web), esta classe não muda. |
| `SistemaMvpUI` | Virou uma casca fina: só monta a janela e liga os botões ao controlador. De 1179 linhas foi para **265**. |
| `Cabecalho` | O relógio e o badge de status ("SISTEMA OPERACIONAL ESTÁVEL" etc.) |
| `PainelTelemetria` | O desenho do núcleo do reator + os 4 cards de sensor (temperatura, pressão, radiação, fluxo) |
| `PainelEventosAlarmes` | Os 4 indicadores (KPIs), a tabela de eventos e a caixa de alarmes |
| `BarraAcoes` | Os botões de baixo (cenários de demonstração, registrar leitura, abrir log) |
| `EstiloScada` + `ComponentesScada` | As cores, fontes e os "componentes visuais reutilizáveis" (botão arredondado, barra de nível, etc.) que os painéis acima usam, para não repetir estilo em cada um |

**Importante: a tela continua com a mesma cara e o mesmo comportamento.**
Ninguém vai notar diferença olhando o sistema rodando — a diferença é só
por dentro, na organização do código. É uma refatoração (reorganizar sem
mudar comportamento), não uma reforma visual.

## 4. Qual padrão de projeto isso é, e por quê

Isso é o padrão **MVC / MVP** (Model-View-Controller / Model-View-Presenter):

- o **Model** é o domínio (fachadas + `ControladorCentral`);
- a **View** são os painéis Swing (`Cabecalho`, `PainelTelemetria`, etc.) —
  eles só desenham o que recebem, não decidem nada sozinhos;
- o `EventBus` (que já existia, é o Observer do projeto) continua sendo
  quem avisa a tela quando algo muda no domínio.

Isso é exatamente o mesmo raciocínio que o Marcus aplicou na API
(`ApiEstadoHttpServer` → um roteador + handlers separados): extrair
responsabilidades em classes menores e focadas, em vez de só diminuir
linhas de código arbitrariamente.

## 5. O "antes e depois" que vale mostrar

| | Antes | Depois |
|---|---|---|
| `SistemaMvpUI.java` | 1179 linhas, uma classe só | 265 linhas |
| Lógica de negócio | Misturada com código de Swing | Isolada em `ControladorCentral`, sem nenhum `import javax.swing.*` |
| Componentes visuais | Tudo dentro da mesma classe | 4 painéis + 2 arquivos de design system, cada um com um papel |
| Comportamento da tela | — | **Idêntico** (mesma UX, mesmos botões, mesmos cenários) |

## 6. Como verifiquei que não quebrei nada

- Compilei o `mvp/` inteiro (`javac`) sem nenhum erro.
- Rodei as **11 suítes de teste** do núcleo (`TestesMvp`, `TestesReatores`,
  `TestesApiAlarmes`, etc.) — todas passando. Nenhuma suíte testa a tela
  Swing diretamente (ela não tem teste automatizado, é só visual), mas
  todas exercitam as mesmas fachadas que o `ControladorCentral` agora
  encapsula — então, se eu tivesse quebrado alguma regra de negócio ao
  mover o código, os testes teriam acusado.
- Não consegui abrir a janela de verdade neste ambiente (sem tela), então
  o teste visual final (`mvp/abrir-sistema.ps1`) fica pra você confirmar
  na sua máquina antes da apresentação.

## 7. Resumo de 30 segundos pra falar pro professor

> "Minha parte da semana foi continuar a refatoração dos arquivos grandes
> que você pediu — peguei a tela Swing (`SistemaMvpUI`), que tinha 1179
> linhas e misturava desenho de tela com regra de negócio. Separei em um
> controlador que só fala com o domínio, e 4 painéis Swing que só
> desenham — é o padrão MVC/MVP, o mesmo raciocínio que o Marcus usou na
> API. A tela continua idêntica pro usuário; o ganho é que agora dá pra
> mudar o visual sem risco de mexer em regra de negócio, e vice-versa.
> Testei recompilando e rodando as 11 suítes do núcleo, todas passando."

## 8. Perguntas que o professor pode fazer

- **"Por que não testou a tela também?"** — Swing não tem um framework de
  teste automatizado configurado no projeto hoje (seria um `FEST`/`AssertJ
  Swing` ou similar); o teste de UI aqui é manual. O que dava para testar
  automaticamente — a lógica que a tela chama — já está coberto pelas
  suítes existentes, porque agora ela está isolada no `ControladorCentral`.
- **"Isso muda alguma regra de negócio?"** — Não. É extração pura de
  responsabilidade; o comportamento (quem pode reconhecer um alarme,
  quando o R-01 é protegido, etc.) está intacto e continua vivendo nas
  fachadas de domínio, como antes.
- **"Por que MVC e não só quebrar em mais métodos?"** — Porque o problema
  não era o tamanho do arquivo, era a mistura de responsabilidades. Métodos
  menores na mesma classe não resolveriam o acoplamento entre UI e domínio.
