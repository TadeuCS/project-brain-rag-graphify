# Project Brain RAG Graphify

![contracts-worker tests](https://img.shields.io/badge/contracts--worker%20tests-139%20passing-brightgreen)
![contracts-worker coverage](https://img.shields.io/badge/contracts--worker%20coverage-97.1%25-brightgreen)
![rag_graph_engine tests](https://img.shields.io/badge/rag__graph__engine%20tests-52%20passing-brightgreen)
![rag_graph_engine coverage](https://img.shields.io/badge/rag__graph__engine%20coverage-98.0%25-brightgreen)
![portal tests](https://img.shields.io/badge/portal%20tests-70%20passing-brightgreen)
![portal coverage](https://img.shields.io/badge/portal%20coverage-98.8%25-brightgreen)
![Java](https://img.shields.io/badge/Java-21-blue)
![Python](https://img.shields.io/badge/Python-3.12-blue)
![Node](https://img.shields.io/badge/Node-22.22.2-blue)

Badges estáticos, atualizados manualmente a partir da última medição local em 2026-12-17 (commit `79cd167`);
cobertura de linhas. Para reproduzir, rode os comandos da seção [Testes](#testes) e leia o resumo do
JaCoCo (`target/site/jacoco/jacoco.csv`), do `pytest --cov` e do `npm run test:coverage`. Cores: verde >= 90%,
amarelo 80-89%, vermelho < 80%.

Base de conhecimento de regras de negócio (RAG + grafo) e um worker de assinatura de contratos, com portal web.

```mermaid
flowchart LR
    Portal[portal React :5173] -->|/api| Engine[rag_graph_engine :8000]
    Portal -->|/contracts-api| Worker[contracts-worker :8080]
    Engine --> Domain[(domain/features: rules.yaml e spec.md)]
    Worker --> PG[(Postgres + pgvector)]
    Worker --> Redis[(Redis)]
    Worker --> LS[LocalStack S3 e SQS]
    Worker --> WM[WireMock: D4Sign e DocuSign]
```

| Módulo | O que é | Doc |
|---|---|---|
| `contracts-worker/` | Java 21 / Spring Boot: SQS -> PDF no S3 -> provedor -> webhook; `GET /contracts` | [README](contracts-worker/README.md), [openapi](contracts-worker/openapi.yaml) |
| `rag_graph_engine/` | Python: busca híbrida (BM25 + vetor, RRF) e grafo; API HTTP | [README](rag_graph_engine/README.md), [openapi](rag_graph_engine/openapi.yaml) |
| `portal/` | React + TypeScript (Vite): grafo, busca e contratos | [README](portal/README.md) |
| `domain/` | Specs e regras por feature, lidas pelo engine | |
| `infra/` | `init.sql`, stubs do WireMock, `init-aws.sh`, teste do compose | |

## Como rodar

```bash
export CONTRACTS_WEBHOOK_HMAC_SECRET="troque-por-um-segredo"   # vazio rejeita todo webhook
docker compose config -q      # valida o compose
docker compose up --build     # sobe a stack (precisa de ~4 GB livres de RAM)
```

Portas (todas em `127.0.0.1`): portal 5173, engine 8000, worker 8080, WireMock 8089, Postgres 5432, Redis 6379,
LocalStack 4566. O serviço `localstack-init` cria bucket, fila, DLQ e `redrivePolicy` e termina. A Evolution API
(WhatsApp) não faz parte da stack: o aviso falha só com log. Para desenvolver o portal sem containers use
`npm run mock` e `npm run dev` em `portal/`.

## Testes

Cada comando roda em um container descartável; em máquina com pouca RAM use `-m 1500m` e, no Maven, trabalhe numa
cópia de `contracts-worker/` junto com `infra/` (os testes leem `infra/` subindo diretórios a partir do módulo).

| Módulo | Comando | Meta |
|---|---|---|
| contracts-worker | `cd contracts-worker && mvn verify` | cobertura JaCoCo >= 90% |
| rag_graph_engine | `cd rag_graph_engine && python -m pytest --cov` | cobertura >= 90% |
| portal | `cd portal && npm test && npm run test:coverage && npm run lint && npm run build` | cobertura >= 90% |
| compose | `python -m pytest infra/tests` e `docker compose config -q` | |

O CI (`.github/workflows/ci.yml`) roda os mesmos comandos: lint sem warnings, build, testes com cobertura e meta de 90%
(JaCoCo `check`, `fail_under` no `pyproject.toml` do engine e `thresholds` no `vite.config.ts` do portal). Cada job
publica no Step Summary uma tabela de testes e cobertura (`scripts/ci_summary.py`) e sobe o relatório como artifact.

Contratos: o portal compara seus snapshots com os `openapi.yaml` reais (`portal/src/test/contract.test.ts`); o engine e o
worker validam as respostas reais contra o próprio `openapi.yaml`.

## Backlog

- `GET /contracts` sem autenticação e sem paginação na UI do portal (só a primeira página de 100).
- Dockerfiles do worker e do portal ainda sem build de ponta a ponta validado; Sonar e testes e2e com a stack de pé pendentes.
- Teste de integração com Redis, Postgres e SQS reais (hoje H2 e mocks).
- WireMock não imita a Evolution API; segredo HMAC e senhas do compose são só para desenvolvimento.
- Decisões: [`docs/adr/`](docs/adr/0001-contrato-de-contratos-e-compose-unico.md).
