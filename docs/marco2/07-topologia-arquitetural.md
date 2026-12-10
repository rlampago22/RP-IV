# 07 — Topologia arquitetural (perfil TechLead)

Atividade do Moodle (07/12): representar a topologia de implantação da solução, no nível que um
TechLead apresentaria (onde cada peça roda, não só o diagrama de classes/pacotes já existente em
`docs/marco1/04-arquitetura-eda.md`). Decisão de hosting: `06-pesquisa-hosting-nuvem.md` (Hetzner
para os processos Java + Postgres, frontend estático à parte).

## Diagrama de implantação

```mermaid
flowchart TB
    subgraph Cliente["Navegador do operador"]
        UI["React (Opção A, SCADA escuro)"]
    end

    subgraph CDN["Hospedagem estática (Vercel / Object Storage)"]
        Front["frontend/ — build Vite"]
    end

    subgraph VM["Hetzner Cloud — 1 VM (2 vCPU / 4 GB)"]
        direction TB
        Nucleo["mvp/ — núcleo EDA\nEventBus + API HTTP própria\nporta 8080"]
        Central["backend/ — Central (Spring Boot)\nAuth, papéis, 2FA, livro de turno\nporta 8081"]
        Nucleo <-->|"HTTP interno\n/api/auth/me, /api/interno/contingencia"| Central
    end

    subgraph DB["Postgres gerenciado (ou na própria VM)"]
        Schema1[("schema nucleo\nhistorico, alarme, auditoria,\nreator, registro_acesso")]
        Schema2[("schema auth\nusuarios, papeis, sessoes,\nlivro_turno")]
    end

    UI -->|"carrega o build"| Front
    UI -->|"fetch /api/*\ncom cookie de sessão"| Nucleo
    UI -->|"fetch /api/auth/*"| Central
    Nucleo -->|JDBC| DB
    Central -->|JDBC| DB
```

## Leitura do diagrama (o que um TechLead quer ver)

1. **Dois processos Java, uma VM.** `mvp/` (núcleo EDA) e `backend/` (Central/auth) são deploys
   independentes, mas compartilham a mesma VM e o mesmo banco — é o "monolito modular" que o
   professor confirmou na avaliação de 07/12 (não é microsserviço, mas também não é um único
   processo monolítico: são dois processos que conversam por HTTP interno, cada um com sua
   responsabilidade).
2. **O frontend não mora na mesma VM.** É só o build estático — sai para CDN/object storage, com
   deploy e rollback independentes do backend.
3. **Um banco, dois schemas.** `nucleo` (domínio operacional: histórico, alarme, auditoria,
   reator, registro de acesso) e o schema de autenticação do `backend/` — já documentado em
   `docs/marco1/02-priorizacao-moscow.md` e nas migrações Flyway (`backend/.../db/migration/`).
   Isso é o que permite os dois processos Java rodarem separados mas consistentes.
4. **Push crítico depende do banco escolhido (Postgres vs H2):** em Postgres, o trigger do banco
   avisa a Central por `LISTEN/NOTIFY`; em H2 (demo local, sem Postgres), o núcleo encaminha o
   evento por código (`EncaminhadorEventosSpring`). Isso já está descrito em
   `docs/api-estado-contrato.md` (seção 6) — o diagrama de implantação só confirma que os dois
   processos precisam estar na mesma rede/alcance de banco para isso funcionar.

## O que fica de fora deste diagrama (de propósito)

- Balanceador de carga / múltiplas réplicas: não fazem sentido agora — o sistema não tem múltiplos
  tenants nem picos de tráfego que justifiquem escalar horizontalmente (ver seção de
  perspectivas para RP5).
- CDN com cache de API: as rotas de API são dinâmicas (estado do reator em tempo real) — só o
  frontend estático se beneficia de CDN.
