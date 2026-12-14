# 06 — Pesquisa de hospedagem em nuvem (entrega final RP4)

Atividade do Moodle (07/12): pesquisar o custo de hospedagem do sistema em serviços de nuvem e
escolher o que melhor atende ao que foi construído, anotando os motivos (custo incluído).

## 1. O que precisa ser hospedado

O sistema tem 3 processos e 1 banco, todos de pé o tempo todo (não é serverless/função sob
demanda — o núcleo simula reatores continuamente e mantém estado em memória entre requisições):

| Peça | Natureza | Observação |
|---|---|---|
| `mvp/` (núcleo EDA) | Processo Java de longa duração | Simula sensores, EventBus, API HTTP própria (`com.sun.net.httpserver`, sem framework) |
| `backend/` (Central/Auth) | Processo Java (Spring Boot) | Login, papéis, 2FA, livro de turno, migrações Flyway |
| `frontend/` | Estático (build Vite/React) | Só HTML/JS/CSS depois do build — pode ir num CDN/estático puro |
| Banco | Postgres (ou H2 em arquivo para demo local) | Schema `nucleo` (núcleo) + schema do `backend/` (auth), no mesmo banco |

Ou seja: **duas VMs/containers de longa duração + um banco gerenciado + hospedagem estática para o
front.** Isso já descarta hospedagem "só de arquivo estático" (Vercel, GCS, Spaces, Hetzner Object
Storage) como solução única — elas servem bem o `frontend/`, mas não rodam os dois processos Java.

## 2. Opções avaliadas

| Serviço | O que seria usado para quê | Custo aproximado (menor tier viável) | Fonte |
|---|---|---|---|
| **Hetzner Cloud (CX/CPX)** | VM para `mvp/` + `backend/` juntos (2 vCPU/4 GB) | Linha CPX22 (ex-CX22), ~€8/mês (~US$9,50) | [Hetzner Cloud Review 2026](https://betterstack.com/community/guides/web-servers/hetzner-cloud-review/) |
| **DigitalOcean Droplet** | Mesma coisa, 2 vCPU/4 GB | ~US$24/mês (há leitura de US$12 dependendo da fonte — checar preço oficial) | [DigitalOcean vs Hetzner](https://betterstack.com/community/guides/web-servers/digitalocean-vs-hetzner/) |
| **AWS (EC2 + RDS)** | EC2 para os processos Java, RDS Postgres gerenciado | t3.medium (2 vCPU/4 GB) ~US$25/mês só a VM; Lightsail (VM mais simples) a partir de US$3,50/mês mas com 512 MB (pouco para 2 processos Java) | sem preço oficial de t3.micro confirmado nesta pesquisa — conferir AWS Pricing Calculator |
| **Azure (App Service/VM + Database)** | VM B2s (2 vCPU/4 GB) ~US$30/mês; B1s (1 vCPU/0,5–1 GB) ~US$3,80/mês, pequeno demais para os dois processos | [June 2026 comparison](https://dev.to/comparedge_com/which-cloud-provider-gives-the-best-price-to-performance-in-june-2026-g65) |
| **GCS / S3 / DO Spaces / Hetzner Object Storage** | Só serviria o `frontend/` (arquivo estático) — não roda `mvp/`/`backend/` | US$0,02–0,023/GB armazenado; egress é o que mais pesa (S3 US$0,09/GB, GCS até US$0,12/GB, Hetzner bem mais barato, ~€6/mês para 1 TB) | [Object storage pricing 2026](https://hackceleration.com/labs/pricing-index/object-storage-pricing) |
| **Vercel** | Só o `frontend/` (build estático/edge) | Plano Hobby gratuito cobre uma demo pequena; não hospeda os processos Java | — |

## 3. Decisão

**Hetzner Cloud para os dois processos Java (`mvp/` + `backend/`) na mesma VM, Postgres gerenciado
ou na própria VM, e o `frontend/` num serviço de arquivo estático (Vercel ou Hetzner Object
Storage) atrás de um domínio único.**

Motivos:

1. **Custo.** Nas pesquisas de 2026, Hetzner é consistentemente a opção mais barata para VM de
   especificação equivalente (2 vCPU/4 GB) — metade a um terço do preço de DigitalOcean, AWS ou
   Azure para a mesma capacidade. Para um projeto acadêmico sem orçamento de empresa, isso pesa
   mais que qualquer outro critério.
2. **O sistema não precisa de nada "serverless".** RP4 é EDA com estado em memória e simulação
   contínua — não existe "função que roda e desliga". Isso elimina a vantagem de Vercel/Cloud
   Functions (cobram por invocação) e torna irrelevante a diferença entre os provedores de object
   storage, que só serviriam o front estático.
3. **Simplicidade de operação.** Uma VM só, com os dois processos Java e o Postgres, é mais fácil
   de manter por uma equipe pequena do que uma arquitetura distribuída (RDS + EC2 + CDN
   separados da AWS, por exemplo) — menos serviços gerenciados para aprender e configurar em
   pouco tempo.
4. **O frontend pode (e deve) sair da mesma VM.** Por ser só o build estático, hospedá-lo à parte
   (Vercel grátis, ou o mesmo Object Storage/CDN do provedor escolhido) reduz carga na VM e dá
   deploy e rollback independentes do backend, sem custo adicional relevante.

**O que NÃO escolhemos e por quê:**

- **AWS/Azure completos (EC2+RDS ou App Service+Database):** mais caro na mesma especificação e
  com mais complexidade de configuração (IAM, VPC, grupos de segurança) do que o projeto precisa
  agora — faria sentido se o sistema crescesse para múltiplos tenants/alta disponibilidade (ver
  RP5, seção de perspectivas).
- **DigitalOcean:** segunda opção razoável (preço médio, boa documentação), mas mais caro que
  Hetzner para a mesma VM.
- **Vercel/GCS/S3/Spaces como hospedagem única:** não rodam os processos Java do núcleo e da
  Central — servem só o frontend.

## 4. Ressalva

Os valores acima vieram de pesquisa em blogs/comparativos de 2026, não direto da página oficial de
cada provedor — há divergência entre fontes (ex.: DigitalOcean 2 vCPU/4 GB aparece como US$12 em
uma fonte e US$24 em outra). Antes de contratar de verdade, confirmar o preço exato na página
oficial de cada provedor.
