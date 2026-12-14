# Contrato — API de Estado (EventBus → T01 Overview)

**Trilha:** Bruno (EventBus, API de estado) · Bernardo (seeds T02) · **Issues:** [#41](https://github.com/rlampago22/RP-IV/issues/41), [#44](https://github.com/rlampago22/RP-IV/issues/44) (S3), [#50](https://github.com/rlampago22/RP-IV/issues/50) (S4)
**Fonte:** `mvp/src/br/edu/unipampa/usina/apiestado/` · **Stub HTTP** (`com.sun.net.httpserver`, JDK puro — Zero External Dependencies, mesmo padrão do resto do `mvp/`)
**Consumidor:** `frontend/src/api/estado.js` (T01 Overview + T02 Sensores, Opção A)

---

## 1. Como rodar

```bat
cd mvp
4-EXECUTAR-API-ESTADO.bat
```

Sobe em `http://localhost:8080`. Em outro terminal:

```bash
cd frontend
npm install
npm run dev
```

O frontend lê a URL base em `VITE_API_BASE_URL` (`frontend/.env.example`, padrão `http://localhost:8080`). Sem o backend rodando, o T01 cai automaticamente para o **mock local** (mesmo formato do contrato) e mostra um aviso — ver seção 4.

---

## 2. Por que um stub e não a migração completa para `backend/`

A migração `mvp/` → `backend/` (Maven/Gradle) é indicada em [`backend-java.md`](backend-java.md) como direção contínua, não obrigatória até o Marco 1. O DoD das issues #41/#44 aceita explicitamente **"mesmo stub ok se documentado"**. Este stub:

- não introduz dependências externas (mantém a filosofia do `mvp/`);
- expõe o estado **derivado apenas dos eventos do EventBus** (`EstadoAgregador`, que implementa `IEventSubscriber` e não conhece `ReatorFacade`/`AlarmeFacade` diretamente) — reforça a regra EDA de que API/Frontend são adaptadores que observam fatos publicados, não o domínio;
- é suficiente para o React consumir dado real e tipado em vez de valores hardcoded soltos no componente.

## 3. Endpoints

| Método | Rota | Efeito |
|--------|------|--------|
| `GET` | `/api/estado` | Retorna o snapshot atual (ver contrato JSON abaixo) |
| `POST` | `/api/tempo-real/iniciar` | Liga a simulação dos 5 reatores (`SimuladorReatores`): cada reator lê os 4 sensores em intervalo próprio, sorteado entre 2 e 8 s |
| `POST` | `/api/tempo-real/pausar` | Desliga a simulação periódica |
| `POST` | `/api/cenarios/normal` | Pausa tempo-real e aplica seed Normal (`CenariosMedicao` → 6 leituras estáveis por sensor) |
| `POST` | `/api/cenarios/observacao` | Seed Observação (Normal + temp 328 °C → `ObservacaoRegistrada`) |
| `POST` | `/api/cenarios/falha` | Simula falha de telemetria no sensor de pressão (`FalhaSensorDetectada`); o status vai a `ATENCAO` até o sensor voltar a reportar |
| `POST` | `/api/cenarios/critico` | Anomalia crítica: temp 372 °C + fluxo 420 → `AlarmeEmitido` |
| `POST` | `/api/demo/anomalia` | Alias do roteiro T03: mesmo efeito de `/api/cenarios/critico` |
| `POST` | `/api/alarmes/{id}/reconhecer` | Publica `AlarmeReconhecido` (corpo JSON opcional: `operador`, `justificativa`; default UI Web) |
| `POST` | `/api/alarmes/{id}/resolver` | Publica `AlarmeResolvido` (corpo JSON opcional: `operador`/`responsavel`, `solucao`) e devolve o sensor do alarme ao ponto normal (nova `MedicaoRegistrada`) |
| `GET` | `/api/auditoria/integridade` | Recalcula a cadeia SHA-256 gravada na tabela `nucleo.auditoria_evento` do banco: `{"integra":true,"entradas":N,"ultimoHash":"..."}` (503 se a auditoria não estiver configurada) |
| `POST` | `/api/acesso/solicitar` | UC04/RF08 — corpo `{credencial, area}`; retorna `RegistroAcesso` e publica `ACESSO_REGISTRADO`. Desde #122, persiste em `nucleo.registro_acesso` (histórico recarregado ao reiniciar, RNF09) |
| `GET` | `/api/acesso/registros` | Lista registros de acesso da sessão |
| `GET` | `/api/historico` | **RF16** — consulta filtrada do histórico operacional (ver seção 5) |
| `GET` | `/api/historico/exportar` | **RF17** — baixa o recorte filtrado em CSV (mesmos parâmetros da consulta) |
| `POST` | `/api/turno?operador=&papeis=` | Declara quem está de serviço, para o histórico registrar o operador |
| `POST` | `/api/turno/liberar` | Fim de turno: volta ao estado não identificado |
| `POST` | `/api/turno/sessao` | **#115** — assume o turno pela sessão da Central (cookie): nome confirmado em `/api/auth/me`, origem `SESSAO_VALIDADA` |
| `GET` | `/api/historico/resumo` | **#115** — resumo operacional do recorte completo (ver seção 10) |

Um sensor fora da faixa segura mantém **um único alarme aberto**: novas leituras violadas do mesmo sensor não criam alarmes duplicados até o alarme ser resolvido. `contadores.alarmes` continua sendo o total emitido na sessão; a UI exibe os alarmes abertos a partir de `alarmes[]`.

Todas as respostas (exceto erro de rota) devolvem o snapshot completo em JSON, para o front sempre re-sincronizar após uma ação. CORS liberado (`Access-Control-Allow-Origin: *`) para consumo local do Vite.

Erros comuns a todas as rotas, tratados num ponto só pelo `RoteadorHttp` (#111): rota desconhecida → **404** `{"erro":"rota nao encontrada"}`; método errado numa rota conhecida → **405** `{"erro":"metodo nao suportado"}`; preflight `OPTIONS` → **204** com `Access-Control-Allow-Methods` listando os métodos daquela rota; falha inesperada no núcleo → **500** `{"erro":"falha interna ao tratar a requisicao"}`. Todas essas respostas também levam o CORS. Barra final no caminho é ignorada (`/api/estado/` = `/api/estado`).

**Cenário num reator específico:** as rotas `/api/cenarios/*` e `/api/demo/anomalia` aceitam `?reator=R-0X`. Com o parâmetro, o cenário é aplicado naquele reator, o tempo real **não** é pausado e só a simulação daquele reator fica segurada por 20 s (`SimuladorReatores.SEGURAR_CENARIO_MS`), para o resultado aparecer antes de a próxima leitura simulada sobrescrevê-lo. Reator inexistente responde **404**. Sem o parâmetro, vale o comportamento original: R-01 e tempo real pausado.

`/api/demo/anomalia` é somente um gatilho do roteiro acadêmico. Não representa uma operação disponível ao operador em produção.

> Must expandido: a UI autenticada envia `operador` no corpo JSON. Sem corpo, mantém-se o default "Operador de Reator (UI Web)" (compatível com `TestesApiAlarmes`).

## 4. Contrato JSON (`GET /api/estado`)

```json
{
  "status": "ESTAVEL",
  "tempoReal": false,
  "atualizadoEm": "2026-09-20T20:37:47.415Z",
  "sensores": [
    {
      "id": 1,
      "tipo": "TEMPERATURA",
      "unidade": "Celsius",
      "valor": 310.5,
      "limiteMinimo": 0.0,
      "limiteMaximo": 350.0,
      "atualizadoEm": "2026-09-20T20:37:44.331Z",
      "historico": [308.0, 309.0, 309.5, 310.0, 310.2, 310.5]
    }
  ],
  "contadores": { "medicoes": 4, "alarmes": 0, "auditoria": 4 },
  "alarmes": [
    {
      "id": "D46AE2F2",
      "reatorId": "R-01",
      "sensorId": 2,
      "severidade": "CRITICA",
      "mensagem": "R-01 · PRESSAO fora da faixa segura: 200.00 bar",
      "status": "ATIVO",
      "criadoEm": "2026-09-20T20:38:01.000Z",
      "operador": null,
      "solucao": null,
      "resolvidoEm": null,
      "resolvidoPor": null
    }
  ],
  "eventos": [
    {
      "ocorridoEm": "2026-09-20T20:37:44.428Z",
      "tipo": "MEDICAO_REGISTRADA",
      "resumo": "reator=R-01 sensor=4 tipo=FLUXO_RESFRIAMENTO valor=1100.00 m3/h faixa=[500.00, 1500.00]"
    }
  ],
  "reatores": [
    {
      "id": "R-03",
      "nivel": "ATENCAO",
      "atualizadoEm": "2026-11-14T17:48:51.214Z",
      "alarmesAtivos": 0,
      "sensores": [
        {
          "id": 3,
          "tipo": "RADIACAO",
          "unidade": "mSv/h",
          "valor": 4.54,
          "limiteMinimo": 0.0,
          "limiteMaximo": 5.0,
          "emAtencao": true,
          "atualizadoEm": "2026-11-14T17:48:51.214Z",
          "serie": [[1794678500000, 2.41], [1794678505800, 3.41], [1794678511214, 4.54]]
        }
      ]
    }
  ]
}
```

### Campos

| Campo | Tipo | Regra |
|-------|------|-------|
| `status` | `"ESTAVEL" \| "ATENCAO" \| "CRITICO"` | **Reator principal (R-01).** `CRITICO` se houver alarme `ATIVO` do R-01; senão `ATENCAO` se houver alarme `RECONHECIDO` do R-01 **ou** sensor do R-01 com `ObservacaoRegistrada` pendente; senão `ESTAVEL` |
| `tempoReal` | `boolean` | Reflete `/api/tempo-real/iniciar` \| `/pausar` |
| `atualizadoEm` | `string` (ISO-8601) | Timestamp do snapshot (não do último evento) |
| `sensores[]` | array | Última leitura conhecida de cada sensor **do R-01** (`MedicaoRegistrada`); vazio até a 1ª leitura. Os outros reatores estão em `reatores[]` |
| `sensores[].historico` | `number[]` | Últimas até 6 leituras do sensor (antigo → atual), buffer no `EstadoAgregador` a partir de `MedicaoRegistrada` — alimenta sparkline/tabela da T02 |
| `contadores.medicoes` | `int` | Total de `MedicaoRegistrada` desde o start do processo |
| `contadores.alarmes` | `int` | Total de `AlarmeEmitido` (não decresce ao resolver) |
| `contadores.auditoria` | `int` | Total de eventos de qualquer tipo publicados no bus (equivalente ao que `AuditoriaSubscriber` grava) |
| `alarmes[]` | array | Todos os alarmes emitidos na sessão, **de todos os reatores**, com `reatorId` de origem e `status` `ATIVO \| RECONHECIDO \| RESOLVIDO`; `criadoEm` registra o disparo, `operador`/`solucao` registram o reconhecimento/solução e `resolvidoEm`/`resolvidoPor` são preenchidos ao resolver |
| `eventos[]` | array | Timeline dos últimos 20 eventos do bus, mais recente primeiro (`MEDICAO_REGISTRADA`, `OBSERVACAO_REGISTRADA`, `FALHA_SENSOR_DETECTADA`, `ALARME_EMITIDO`, `ALARME_RECONHECIDO`, `ALARME_RESOLVIDO` — os 6 eventos obrigatórios de [`ui/direcao-opcao-a.md`](ui/direcao-opcao-a.md)) |
| `reatores[]` | array | Os 5 reatores (RF19–RF21), ordenados por `id`. Alimenta a aba Monitoramento |
| `reatores[].nivel` | `"ESTAVEL" \| "ATENCAO" \| "CRITICO"` | Lâmpada do reator, pela **leitura atual**: `CRITICO` se algum sensor está fora do limite seguro; senão `ATENCAO` se algum gerou observação na última leitura; senão `ESTAVEL`. Não depende do ciclo do alarme — volta ao verde quando a leitura volta |
| `reatores[].alarmesAtivos` | `int` | Alarmes `ATIVO` daquele reator. Separado do `nivel` porque o alarme continua ativo até alguém reconhecer |
| `reatores[].sensores[].serie` | `[epochMillis, valor][]` | Até 60 leituras (antigo → atual), com o instante de cada uma: os reatores atualizam em intervalo variável e o gráfico usa eixo de tempo real. Par em vez de objeto para reduzir o payload de cada push |

### Vários reatores

Os eventos `MEDICAO_REGISTRADA`, `OBSERVACAO_REGISTRADA`, `FALHA_SENSOR_DETECTADA` e `ALARME_EMITIDO` carregam `reatorId` (`R-01` a `R-05`) e o `resumo` começa com `reator=R-0X`. Os ids de sensor (1 a 4) se repetem em todos os reatores, então a chave de um sensor é sempre reator + sensor. Construtores sem reator assumem `R-01`, para o código anterior a 5 reatores continuar funcionando.

O histórico operacional (seção 5) cobre os 5 reatores desde 16/11 (cada um com seu próprio ciclo de leitura — ver `?reator=` na seção 5); antes disso só registrava o R-01. Os cenários vão para o R-01 quando chamados sem `?reator=` (seção 3).

Para subir uma segunda instância sem disputar a porta: `-Dusina.api.porta=18080` (padrão 8080) e `-Dusina.push.destino=...` para não empurrar para o Spring da instância principal.

## 5. Consulta do histórico operacional (`GET /api/historico`) — RF16

Fonte: `mvp/src/.../historicooperacional/`. O `HistoricoSubscriber` grava uma linha por reator a cada **ciclo completo** dos 4 sensores RF-1 daquele reator. Desde 21/11 (#97) a persistência é em banco — tabela `nucleo.historico_operacional`, via `ConexaoBanco`/JDBC (mesmo padrão da auditoria, #99) — e não mais em arquivo; o antigo `mvp/dados/historico-operacional.csv` é importado uma única vez, na primeira subida, se a tabela estiver vazia. A rota consulta o banco; `?reator=R-0X` filtra para um reator (sem o parâmetro, traz os 5). Linhas antigas sem a coluna `reator_id` (gravadas antes de 16/11) são lidas como R-01, que é o que de fato eram.

> **Por que snapshot por ciclo, e não uma linha por medição:** uma `MedicaoRegistrada` pertence a um sensor só. No modelo por medição, filtrar "temperatura entre X e Y **e** pressão entre W e Z" retornaria sempre vazio. Gravando os 4 parâmetros do mesmo ciclo numa linha, o filtro combinado passa a fazer sentido.

### Parâmetros (todos opcionais, combinam com **E**)

| Parâmetro | Tipo | Observação |
|---|---|---|
| `de` / `ate` | ISO-8601 | Limites do período, inclusivos |
| `temperaturaMin` / `temperaturaMax` | decimal | Faixa em °C |
| `pressaoMin` / `pressaoMax` | decimal | Faixa em bar |
| `radiacaoMin` / `radiacaoMax` | decimal | Faixa em mSv/h |
| `fluxoMin` / `fluxoMax` | decimal | Faixa em m³/h |
| `operador` | texto | Casa por trecho, sem distinguir maiúsculas |
| `reator` | `R-01`..`R-05` | Sem o parâmetro, traz os 5 reatores |
| `limite` | int | Padrão 500, teto 5000 |

Critério malformado (faixa não numérica, data fora do ISO-8601, faixa ou período invertidos) devolve **HTTP 400** com `{"erro":"..."}` — nunca 500, e nunca um resultado vazio silencioso que o operador leria como "não há registros".

### Resposta

```json
{
  "total": 142,
  "retornados": 142,
  "truncado": false,
  "filtro": {
    "de": "2026-10-05T12:00:00Z", "ate": null,
    "temperatura": { "min": 310.0, "max": 320.0 },
    "pressao": { "min": null, "max": null },
    "radiacao": { "min": null, "max": null },
    "fluxo": { "min": null, "max": null },
    "operador": null,
    "reatorId": null
  },
  "registros": [
    {
      "reatorId": "R-01",
      "instante": "2026-10-05T14:04:17.383Z",
      "temperatura": 312.0, "pressao": 155.17,
      "radiacao": 2.41, "fluxoResfriamento": 1102.14,
      "alarmesAtivos": 0, "alarmesReconhecidos": 0, "observacaoPendente": true,
      "status": "ATENCAO",
      "operador": "Ana Operadora",
      "papeisOperador": ["OPERADOR_REATOR"],
      "origemOperador": "DECLARADO_PELA_UI"
    }
  ]
}
```

| Campo | Regra |
|---|---|
| `total` | Linhas que casaram com o filtro |
| `retornados` | Quantas vieram nesta resposta (pode ser menor que `total`) |
| `truncado` | `true` quando o limite cortou — a interface deve avisar, para o operador não achar que viu tudo |
| `status` | **Derivado**, não armazenado: `CRITICO` se há alarme ativo; senão `ATENCAO` se há alarme reconhecido ou observação pendente; senão `ESTAVEL`. Mesma regra do `EstadoAgregador` |
| `origemOperador` | `NAO_IDENTIFICADO` · `DECLARADO_PELA_UI` · `SESSAO_VALIDADA` |

### Exportação (`GET /api/historico/exportar`) — RF17

Aceita **os mesmos parâmetros de filtro** da consulta e devolve o recorte como arquivo:

```
Content-Type: text/csv; charset=utf-8
Content-Disposition: attachment; filename="historico-operacional-2026-10-05T14-30-00Z.csv"
```

O conteúdo usa o mesmo cabeçalho e formato de linha do antigo arquivo persistido (`SnapshotOperacional.CABECALHO`/`linhaCsv()`) — quem abre o download vê a mesma estrutura de sempre, agora servida a partir do banco.

Duas decisões registradas:

- **O parâmetro `limite` é ignorado aqui.** A consulta limita para não travar o navegador; a exportação não pode, porque um arquivo cortado em silêncio é pior que nenhum arquivo. Quem exporta leva o conjunto completo que casou com o filtro.
- **O arquivo começa com BOM UTF-8.** Sem ele o Excel não reconhece a codificação e nomes acentuados de operador (ex.: "Supervisão Central", que é um dos papéis do bootstrap) saem corrompidos na planilha.

### Operador de serviço (`POST /api/turno/sessao`, issue #115)

É o caminho que a tela usa. Ao entrar na Central, e a cada 30 s, o frontend chama
`POST /api/turno/sessao` com `credentials: 'include'`: o navegador manda o cookie de sessão da Central
(cookie vale por host, não por porta). O núcleo repassa o cookie para `GET {Central}/api/auth/me` e:

| Resposta da Central | Núcleo |
|---|---|
| 200, papel de operação (`OPERADOR_REATOR`, `SUPERVISAO_CENTRAL`, `ADMINISTRADOR_SISTEMA`) | Grava o **nome vindo da Central** como `SESSAO_VALIDADA`; responde 200 com o turno |
| 200, outro papel (guarda) | 403, turno inalterado |
| 401/403 (sem sessão, cookie forjado ou expirado) | 401, turno inalterado |
| Fora do ar | 503 — "não sei" não é "sessão inválida" |

- **Vence sem renovação:** sem nova chamada em 90 s (navegador fechado sem "Sair"), o turno volta a
  `NAO_IDENTIFICADO` — o nome de quem foi embora não continua assinando leituras. Renovar mantém
  `identificadoEm` do início do turno. "Sair" chama `/api/turno/liberar` antes do logout.
- **CORS com credenciais:** só a origem da tela (`-Dusina.ui.origem` / `USINA_UI_ORIGEM`, padrão
  `http://localhost:5173`) recebe `Access-Control-Allow-Origin` + `Allow-Credentials`; nunca `*`.
- Endereço da Central: `-Dusina.central.url` / `USINA_CENTRAL_URL` (padrão `http://localhost:8081`).
- Enquanto o turno não está registrado, o cabeçalho da tela mostra **TURNO NÃO REGISTRADO**.

**Rota antiga, declarada** (`POST /api/turno?operador=<nome>&papeis=<A|B>`): continua para testes e
scripts, sempre como `DECLARADO_PELA_UI`.

> **A rota declarada nunca afirma `SESSAO_VALIDADA`.** Ela não valida sessão — a autenticação roda em outro processo (Spring Boot em `backend/`, porta 8081, sessão por cookie server-side, fora do alcance do `mvp/`). Por isso ela não pode afirmar `SESSAO_VALIDADA`: senão um `curl` se passaria por identidade verificada. `SESSAO_VALIDADA` fica reservado para quando a autenticação for integrada.
>
> Antes do #115 a tela não chamava rota nenhuma, e as leituras saíam sem operador. Com a rota
> de sessão, o nome passa a ser verificado; leituras antigas continuam sem nome (não há como
> atribuir depois sem inventar), e o relatório as mostra como "sem operador logado".
>
> Na rota declarada, o campo `operador` no histórico é **conveniência de leitura**, não prova. A fonte auditável de quem estava de serviço é a tabela `registro_autenticacao` do backend de autenticação, que grava cada login com `registrado_em`.

---

## 6. Push de dado crítico por SSE + polling da rotina (issue #96)

Pedido do professor em 16/11: **dado crítico dispara push imediato; dado rotineiro continua
por polling.** O frontend busca `GET /api/estado` a cada 2 s (rotina) e mantém aberto o canal
SSE, por onde o núcleo empurra na hora **só** os eventos críticos:

| Vai por push imediato | Fica para o polling (até 2 s) |
|---|---|
| `ALARME_EMITIDO` — leitura fora da faixa segura | `MEDICAO_REGISTRADA` |
| `FALHA_SENSOR_DETECTADA` | `OBSERVACAO_REGISTRADA` (faixa de atenção) |
| `PROTOCOLO_CONTINGENCIA_ATIVADO` / `_ENCERRADO` | `ALARME_RECONHECIDO`, `ALARME_RESOLVIDO`, `ACESSO_REGISTRADO` |

O canal SSE fica no **Spring (8081)**, não nesta API: `GET /api/eventos` devolve um
`SseEmitter` e exige sessão autenticada, então só quem fez login recebe o push.

**Quem dispara o push depende do banco** (issue #108, pedido do professor em 23/11). Em cada
configuração há **uma** origem só, para o mesmo evento não chegar duas vezes:

| Banco | Origem do push crítico | Onde |
|---|---|---|
| **Postgres** (demo/produção) | **Trigger de banco**: `CREATE TRIGGER` + `pg_notify` | `backend/src/main/resources/db/vendor/postgresql/V9__trigger_push_critico.sql` |
| **H2** (padrão, testes do `mvp/` e do backend) | `EncaminhadorEventosSpring`, assinante do `EventBus` | `mvp/.../apiestado/EncaminhadorEventosSpring.java` |

O `ApiEstadoMain` decide pela URL do banco (`ConexaoBanco.isPostgres()`): com Postgres ele não
cria o encaminhador e escreve `[PUSH] Banco Postgres: o push critico sai do trigger do banco` no
console. Os dois caminhos terminam no mesmo `CanalSse`, então a distribuição é uma só.

### 6.1 Postgres: trigger de banco (#108)

```text
núcleo grava nucleo.historico_operacional   Central grava emergencia.status
   └─ trg_push_leitura_critica                 └─ trg_push_protocolo_contingencia
         └──────── pg_notify('usina_evento_critico', {tipo, ...}) ────────┘
                         ├─ OuvinteGatilhoBanco  (Spring, LISTEN; só perfil postgres)
                         │     └─ DisparoGatilhoBanco: GET <núcleo>/api/estado
                         │           └─ CanalSse  ->  EventSource no navegador
                         └─ OuvinteContingenciaBanco  (núcleo, LISTEN; só eventos de protocolo)
                               └─ SincronizadorContingencia.sincronizar()  ->  EventBus do núcleo
```

| Trigger | Tabela | Dispara quando | Evento |
|---|---|---|---|
| `trg_push_leitura_critica` | `nucleo.historico_operacional` (`AFTER INSERT`) | um valor da linha está **fora da faixa segura** do cadastro (`nucleo.sensor_reator`) e não estava fora na linha anterior do mesmo reator | `ALARME_EMITIDO` |
| | | `sensores_em_falha` não está vazia | `FALHA_SENSOR_DETECTADA` |
| `trg_push_protocolo_contingencia` | `emergencia` (`AFTER UPDATE OF status`) | `status` passa a `PROTOCOLO_ATIVO` | `PROTOCOLO_CONTINGENCIA_ATIVADO` |
| | | `status` sai de `PROTOCOLO_ATIVO` para `ENCERRADA` | `PROTOCOLO_CONTINGENCIA_ENCERRADO` |

Detalhes que importam:

- **O `pg_notify` leva só o tipo e a chave** (`reatorId`/`sequencia` ou `emergenciaId`). O front
  trata tudo o que chega pelo SSE como o snapshot inteiro, então o Spring busca
  `GET /api/estado` no núcleo (`app.nucleo-url`, padrão `http://localhost:8080`) e empurra esse
  snapshot — mesmo formato do caminho H2, e o front não muda.
- **Quem decide que a leitura é crítica é o banco.** A função `nucleo.tipos_fora_da_faixa` compara
  os 4 valores da linha com `limite_minimo`/`limite_maximo` de `nucleo.sensor_reator` — mesma regra
  do `AvaliadorFaixaSegura`: `valor < limite_minimo` ou `valor > limite_maximo`. O trigger não lê a
  coluna `sensores_em_alarme` (o veredito do Java). Falha de sensor é diferente: é o sensor parar de
  responder, não um valor, então ela vem da coluna `sensores_em_falha`.
- **Valor que continua fora da faixa não repete o push.** O núcleo grava uma linha por ciclo de
  leituras; o trigger avalia também a linha anterior do reator e só notifica o parâmetro que
  *entrou* fora da faixa agora.
- **Importação do CSV legado não notifica.** Na primeira vez em Postgres o núcleo importa o
  histórico antigo (milhares de linhas, centenas fora da faixa) numa transação só, marcada com
  `set_config('usina.importacao_legado', 'on', true)`; o trigger ignora as linhas dessa transação.
  A marca é local à transação e some no commit.
- **Contingência: o núcleo também escuta o banco.** No Postgres o `SincronizadorContingencia` não
  consulta mais a Central a cada 1 s: o `OuvinteContingenciaBanco` faz `LISTEN` no mesmo canal e
  sincroniza na hora em que chega um aviso de protocolo. A cada (re)conexão ele sincroniza antes de
  escutar (o que mudou com a escuta fora não se perde), e se a Central não responder repete a cada
  1 s até responder (falha segura). No H2 o polling de 1 s continua.
- **O Spring ainda confere o snapshot da contingência.** O mesmo aviso chega ao Spring e ao núcleo ao
  mesmo tempo; se o Spring pedir o snapshot antes de o núcleo sincronizar, ele ainda não mostra o
  protocolo. Por isso, para os dois eventos de protocolo, o Spring repete a busca até o snapshot
  refletir a mudança (dezenas de ms na prática; teto de 3 s).
- **No `ApiEstadoMain`, o `EstadoAgregador` é inscrito antes do `HistoricoSubscriber`**: quando a
  linha é gravada (e o trigger dispara), o snapshot já contém o alarme que a gerou.
- **Sem fila para quem não escuta:** se a conexão do `LISTEN` cair, o `OuvinteGatilhoBanco`
  reabre em 2 s; o que for notificado nesse intervalo se perde e chega pelo polling (até 2 s).
- **Migração só do Postgres:** a pasta `db/vendor/postgresql` entra no Flyway apenas pelo
  `application-postgres.yml`. Ela ocupa a **V9**; a próxima migração comum (`db/migration`) deve
  ser **V10**.

Limitações conhecidas:

- O trigger avalia as linhas que o núcleo grava no histórico: a cada ciclo completo de leituras e a
  cada mudança de condição. Com o tempo real ligado, um valor fora da faixa é avaliado pelo banco no
  máximo um ciclo depois, mesmo que o Java não tenha emitido o alarme. Com o tempo real pausado, só
  as transições gravam linha.
- Falha de sensor só gera linha (e portanto push) depois que o reator já tem leitura dos 4
  parâmetros RF-1 (regra do `HistoricoSubscriber`); antes disso ela chega pelo polling.
- "Entrou fora da faixa" compara com a linha anterior do reator, qualquer que seja a origem dela. Se a
  última linha importada do CSV legado de um reator estiver fora da faixa, a primeira leitura ao vivo
  fora da faixa no mesmo parâmetro não avisa (só a próxima entrada, depois de voltar ao normal). Com
  o CSV atual não acontece: ele só tem o R-01, e a última linha está dentro da faixa.
- Push da ativação de protocolo feita enquanto a escuta do Spring está caindo/reconectando (até 2 s)
  se perde; o núcleo recupera o estado ao reconectar e o front vê pelo polling.

### 6.2 H2: encaminhador do barramento

No H2 não há trigger nem `LISTEN/NOTIFY`. O gatilho é o `EncaminhadorEventosSpring` (lista em
`TIPOS_CRITICOS`): uma leitura fora da faixa segura vira `ALARME_EMITIDO` no `AlarmeFacade`, e
esse evento é encaminhado ao Spring no mesmo instante, sem esperar a próxima consulta.

Como o `EventBus` vive no processo do `mvp/` e o Spring não tem referência a ele, há uma
ponte entre os dois:

```text
EventBus (mvp, 8080)
   └─ EncaminhadorEventosSpring   (assinante global; só repassa TIPOS_CRITICOS)
         └─ POST http://localhost:8081/api/eventos/publicar   {tipo, estado}
               └─ EventoPushController  (Spring, 8081)
                     └─ CanalSse  ->  EventSource no navegador
```

O encaminhador é registrado **depois** do `EstadoAgregador`, porque o `EventBus` notifica
na ordem de inscrição: assim o snapshot enviado já inclui o evento que disparou o push.
O envio é assíncrono (`HttpClient.sendAsync`) para não bloquear o barramento, e falha em
silêncio quando o Spring está fora do ar — com um único aviso no console.

### Rotas (porta 8081)

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET` | `/api/eventos` | Fluxo `text/event-stream`. Exige sessão. O navegador abre com `EventSource(url, { withCredentials: true })` |
| `POST` | `/api/eventos/publicar` | Ponte interna chamada pelo `mvp/` (só no H2; no Postgres a origem é o trigger). Corpo `{tipo, estado}`. Só aceita chamada de loopback |

### Formato de cada mensagem

| Campo | Valor |
|-------|-------|
| `event` | tipo do evento crítico — `ALARME_EMITIDO`, `FALHA_SENSOR_DETECTADA`, `PROTOCOLO_CONTINGENCIA_ATIVADO`, `PROTOCOLO_CONTINGENCIA_ENCERRADO` |
| `data` | `EstadoSnapshot` completo (seção 4) |

```text
event: ALARME_EMITIDO
data: {"status":"CRITICO","alarmes":[{...,"status":"ATIVO"}],...}
```

---

## 7. Consumo no frontend

`frontend/src/api/estado.js` define `ESTADO_MOCK` (mesmo formato acima) usado como fallback quando o `fetch` falha. O estado chega por dois produtores que publicam no mesmo sujeito `frontend/src/state/EstadoObservavel.js` (que descarta estado repetido): o **polling** de `/api/estado` a cada 2 s em `EstadoContext.jsx` (rotina) e o **push** de `frontend/src/api/eventos.js`, que abre o `EventSource` de `/api/eventos` na Central (8081) e publica cada evento crítico assim que chega. Se o SSE cair, a tela não vai para o mock: os alarmes passam a chegar pelo polling, no máximo um ciclo depois. T01 (`OverviewPage.jsx`), T02 (`SensoresPage.jsx` — seeds Normal/Observação + histórico) e o shell (badge/banner em `main.jsx`) leem exclusivamente desse contexto. A aba **Monitoramento** (`MonitoramentoPage.jsx`) lê `reatores[]` do mesmo contexto; cada bloco de reator é memorizado pelo `atualizadoEm` do seu reator, então só redesenha quando chega leitura dele.

**Reator selecionado entre abas:** todas as abas têm o mesmo seletor (`components/SeletorReator.jsx`) e a escolha fica na URL (`?reator=R-03`, ver `state/reatorSelecionado.js`). O menu repassa o parâmetro, então trocar de aba mantém o filtro. Para o filtro não esconder alarme sem avisar, o banner de alarme do topo ignora o filtro e cada aba filtrada mostra quantos alarmes ativos existem em outros reatores. O selo do topo mostra a usina inteira.

## 8. Testes

```bat
cd mvp
2-TESTAR-MVP.bat
```

O script compila e roda todos os suites em sequência, abortando no primeiro que falhar.

> O `javac` não expande `**`, e o `cmd` também não — um comando como `javac ... src\br\edu\unipampa\usina\**\*.java` falha com `error: Invalid filename`. O `executar-mvp.ps1` resolve isso com `Get-ChildItem -Recurse`. Use o `.bat`.

| Suite | Cobre |
|---|---|
| `TestesMvp` | 11 cenários Must (RF01–RF06, RNF03/04/05/09) + histórico curto do T02 |
| `TestesApiEstado` | `EstadoAgregador`/`EstadoJson`: transições ESTÁVEL → ATENÇÃO → CRÍTICO, ciclo do alarme e campos obrigatórios do JSON |
| `TestesApiAlarmes` | Ciclo HTTP do alarme: anomalia → reconhecer → resolver |
| `TestesHistorico` | Amostragem por ciclo, status derivado, operador de serviço e recuperação após reinício (RNF09) |
| `TestesApiHistorico` | `GET /api/historico`: período, faixas, combinação **E**, operador, limite/truncamento, HTTP 400 em critério inválido, e as rotas de turno |
| `TestesReatores` | 5 reatores: estado separado por reator, lâmpada verde/amarela/vermelha, alarme com reator de origem, série com teto de 60 pontos, campos do R-01 preservados, histórico com linha própria por reator (não mais isolado no R-01) e cenário via HTTP com `?reator=` (só o reator alvo muda, tempo real segue ligado, 404 para reator inexistente, sem parâmetro mantém o comportamento antigo) |
| `TestesCadastroReatores` | Cadastro em banco (#96): carga inicial igual à V8, idempotência, reator desativado/alterado direto no banco, simulador partindo dos setpoints do banco, **sincronizador** (inclui, ajusta, desativa e reativa reator sem reiniciar: simulador, rotas de cenário, painel e evento `CADASTRO_REATOR_ATUALIZADO`) e pico de radiação calculado da faixa cadastrada |
| `TestesPushCritico` | Só `TIPOS_CRITICOS` vão por push para a Central; leitura normal e de observação ficam para o polling |
| `TestesRoteadorHttp` | Roteador da API (#111): preflight e `Access-Control-Allow-Methods` por rota, 405, 404, barra final, 400/503 dos handlers, CSV da exportação, e o roteador sozinho (trecho capturado do caminho, exceção vira 500 e o servidor segue no ar) |

## 9. Cadastro de reatores (issue #96)

Reatores, sensores, faixas e setpoints ficam em `nucleo.reator` / `nucleo.sensor_reator` (migração V8; o núcleo cria as tabelas e a carga inicial se o backend ainda não migrou). Quem altera é a tela **Reatores** do front, só para o `ADMINISTRADOR_SISTEMA`, pela Central (8081):

| Rota (8081) | O que faz |
|---|---|
| `GET /api/reatores` | Todos os reatores (em operação e fora), com os sensores |
| `GET /api/reatores/padrao` | Faixas e setpoints com que um reator novo entra |
| `POST /api/reatores` | Inclui o próximo (`R-06`, `Reator-06`…) com os 4 sensores RF-1; corpo opcional `{"sensores":[{"sensorId":1,"setpoint":300}, …]}` |
| `POST /api/reatores/{id}` | Ajusta faixas/setpoints dos sensores informados (os outros ficam) |
| `POST /api/reatores/{id}/desativar` · `/reativar` | Tira de operação / devolve. Não há exclusão: alarmes, histórico e auditoria apontam para o reator. O `R-01` (principal) não sai |

- Todas as escritas são **ações críticas** (digital, RNF08 → 428 sem confirmação) e entram na trilha encadeada da Central como `REATOR_INCLUIDO:R-06`, `REATOR_AJUSTADO:…`, `REATOR_DESATIVADO:…`, `REATOR_REATIVADO:…`.
- Validação (backend e tela): `limite mín. < atenção mín. ≤ setpoint ≤ atenção máx. < limite máx.`
- Tudo por `POST` porque o CORS da Central só libera `GET`/`POST`.

**Sem reiniciar o núcleo:** o `SincronizadorCadastroReatores` relê o cadastro a cada 2 s e aplica só a diferença — reator novo ganha facade, entra no `SimuladorReatores` e publica a leitura inicial; reator ajustado troca os sensores na facade (faixa nova vale na próxima leitura) e os setpoints no simulador (o valor vai se movendo até o novo ponto); reator desativado sai das rotas de cenário e do simulador. Cada mudança publica `CADASTRO_REATOR_ATUALIZADO` no EventBus: a auditoria do núcleo registra e o `EstadoAgregador` inclui ou tira o reator de `reatores[]` — o front não precisa saber do cadastro.

**Limitação conhecida:** as linhas de referência da faixa de atenção nos gráficos do front vêm de `frontend/src/data/sensores.js` (fixas por tipo de sensor). A lâmpada amarela e os alarmes seguem a faixa cadastrada (decididos no núcleo); só a linha tracejada do gráfico não acompanha uma faixa alterada.

## 10. Livro de turno — relatório do dia (issue #115)

O botão **Relatório do dia** da tela Histórico deixou de ser fictício: mostra o **livro de turno**,
registros escritos pelos operadores (passagem de turno, motivo de alerta, teste realizado, aviso).
Ficam na Central (8081), na tabela `livro_turno_entrada` (migração comum **V10**, H2 e Postgres) —
e não em `nucleo.historico_operacional`, que só guarda fato derivado do EventBus (RNF03).

| Rota (8081) | O que faz |
|---|---|
| `GET /api/livro-turno?de=&ate=&reator=` | Entradas de `[de, ate]` (instantes ISO-8601; o front manda o dia local, como no histórico), em ordem de registro. Sem `reator`, todos. Período de no máximo 31 dias |
| `POST /api/livro-turno` | Registra `{"reatorId","tipo","texto","destinatario"?,"corrigeId"?}`. `tipo`: `PASSAGEM_TURNO`, `MOTIVO_ALERTA`, `TESTE_REALIZADO`, `AVISO`. Responde 201 com a entrada gravada |

- **Autor da sessão:** `autorEmail`/`autorNome` saem do usuário logado; o corpo não escolhe o autor
  (campos extras são ignorados). Exige papel `OPERADOR_REATOR`, `SUPERVISAO_CENTRAL` ou
  `ADMINISTRADOR_SISTEMA` (403 sem sessão ou para o `GUARDA_ACESSO`).
- **Append-only:** não há rota de editar nem de apagar (a entidade é `@Immutable` e o repositório
  só expõe gravar/consultar). Correção é uma entrada nova com `corrigeId`; a original continua no
  relatório, marcada como corrigida.
- **Validação:** reator cadastrado, texto de 1 a 1000 caracteres, `destinatario` só na passagem de
  turno, `corrigeId` existente — senão 400 com `{"mensagem": ...}`.
- Cada registro entra na trilha encadeada da Central como `LIVRO_TURNO_REGISTRADO`.

### Resumo operacional do dia (`GET /api/historico/resumo`, núcleo 8080)

Aceita os mesmos filtros da consulta (seção 5) e devolve o resumo do recorte **completo** — ignora
`limite`, porque resumo de linhas cortadas sairia errado sem aviso:

```json
{
  "filtro": { ... }, "leituras": 197,
  "primeiraLeitura": "...", "ultimaLeitura": "...", "lacunaSegundos": 300, "reatores": ["R-01"],
  "parametros": { "temperatura": { "minimo": 289.3, "media": 305.5, "maximo": 319.0 }, "pressao": {...},
                  "radiacao": {...}, "fluxoResfriamento": {...} },
  "porStatus": { "ESTAVEL": { "leituras": 176, "segundos": 938 }, "ATENCAO": {...}, "CRITICO": {...} },
  "totalOcorrencias": 11,
  "ocorrencias": [ { "reatorId": "R-01", "inicio": "...", "fim": "...", "piorStatus": "ATENCAO",
                     "sensores": ["1:TEMPERATURA"], "leituras": 3, "emAndamento": false } ],
  "leiturasComFalha": 0, "sensoresComFalha": [],
  "totalTurnos": 3,
  "turnos": [ { "nome": "", "origem": "NAO_IDENTIFICADO", "inicio": "...", "fim": "...", "leituras": 40 },
              { "nome": "Ana Operadora", "origem": "SESSAO_VALIDADA",
                "inicio": "...", "fim": "...", "leituras": 157 } ]
}
```

- **Tempo por status:** intervalo entre leituras consecutivas do mesmo reator, atribuído ao status da
  primeira. Intervalo acima de `lacunaSegundos` (5 min) é núcleo parado: não conta tempo e encerra a
  ocorrência aberta. Com vários reatores, os tempos somam (horas-reator).
- **Ocorrência:** leituras consecutivas do mesmo reator fora de `ESTAVEL`; `emAndamento` quando o
  recorte termina com ela aberta. A lista traz no máximo 100; `totalOcorrencias` diz quantas houve.
- `sensoresComFalha` vem como `"R-01 2:PRESSAO"` (o id do sensor se repete entre reatores).
- **Turno:** leituras seguidas com o mesmo operador e a mesma origem, sem lacuna. Nome vazio é trecho
  sem operador logado — vem como turno próprio para o relatório mostrar, em vez de esconder. Lista
  com no máximo 100; `totalTurnos` diz quantos houve.

**Na tela:** o relatório traz, nesta ordem, quem operou, o resumo operacional (mín/média/máx e tempo
por status), as ocorrências de alarme e falhas, as emergências abertas no dia (`GET /api/emergencias`,
filtradas na tela; a emergência não guarda reator, então aparece em qualquer reator) e o livro de
turno com a contagem por tipo. O livro mostra todas as entradas do dia e do reator selecionado, de
todos os autores (a passagem de turno envolve quem sai e quem entra).

A tela Histórico abre com três cards, um por intenção:

1. **Escrever no livro de turno** — o único lugar de escrita, sempre no livro de **hoje** (registro
   novo é do momento em que é escrito). Mostra os registros de hoje com "Corrigir".
2. **Ver relatório de um dia** — escolhe a data (padrão: hoje) e abre o relatório do dia inteiro,
   **só consulta**, inclusive um dia sem saída de operação.
3. **Análise das saídas de operação** — a busca por período/operador com gráficos e CSV (RF16/RF17);
   dentro de uma saída, "Relatório do dia" abre o mesmo relatório de consulta.

O PDF sai pelo
navegador (Imprimir → Salvar como PDF), com os gráficos se "Anexar gráficos ao PDF" estiver marcado;
os gráficos não são guardados como imagem porque são redesenhados do histórico gravado, que não muda.
