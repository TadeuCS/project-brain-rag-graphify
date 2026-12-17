# Project Brain RAG Graphify

![CI](https://github.com/TadeuCS/project-brain-rag-graphify/actions/workflows/ci.yml/badge.svg?branch=main)

Base de conhecimento de regras de negócio (busca híbrida RAG + grafo) e um worker idempotente de assinatura de contratos, com portal web. Tudo sobe com um único `docker-compose.yml`.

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

## Em 30 segundos

- **Problema:** regras de negócio ficam espalhadas em specs, código e tabelas; e a assinatura de contratos precisa ser confiável mesmo com mensagens duplicadas e provedores instáveis.
- **Solução:** três módulos que se integram por contratos OpenAPI: um engine Python (BM25 + vetor com fusão RRF e grafo Feature -> Regra -> Serviço -> Tabela -> Evento -> Provedor), um worker Java 21 / Spring Boot (SQS -> PDF no S3 -> provedor -> webhook) e um portal React.
- **Diferencial técnico:** idempotência em duas camadas (`SETNX` no Redis + constraint única no Postgres), webhook com HMAC-SHA256 em tempo constante e testes de contrato que falham quando snapshot e `openapi.yaml` divergem.
- **Medido:** 139 + 52 + 70 testes passando e cobertura de 97,1% / 98,0% / 98,8% (worker, engine, portal), com meta de 90% no build. Medição local, não do CI.

## Destaques de engenharia

| Decisão | Como é feita | Onde ver |
|---|---|---|
| Idempotência em duas camadas | `SETNX` com TTL no Redis e constraint única no Postgres; duplicata devolve o resultado anterior; lock por `contract_number` com compare-and-delete via Lua | [`contracts-worker/README.md`](contracts-worker/README.md) |
| Entrega confiável | A mensagem SQS só é apagada após sucesso; ao atingir `max-receive-count` ou com JSON inválido vai para a DLQ e o contrato vira `FAILED` | [`contracts-worker/README.md`](contracts-worker/README.md), [`infra/localstack/init-aws.sh`](infra/localstack/init-aws.sh) |
| Máquina de estados no domínio | Transições inválidas lançam `InvalidStatusTransitionException`; webhook e reconciliador as ignoram sem erro; o provedor tem a palavra final | [`contracts-worker/README.md`](contracts-worker/README.md) |
| Webhook seguro | HMAC-SHA256 em tempo constante sobre os bytes brutos do corpo; sem segredo configurado, todo webhook é rejeitado | [`contracts-worker/README.md`](contracts-worker/README.md) |
| Contract-first | Cada serviço mantém seu `openapi.yaml`; o portal compara snapshots com os arquivos reais e engine e worker validam as respostas reais contra o próprio contrato | [`ADR-0001`](docs/adr/0001-contrato-de-contratos-e-compose-unico.md), [`portal/src/test/contract.test.ts`](portal/src/test/contract.test.ts) |
| DTO público enxuto | `GET /contracts` paginado (size 1-100) expõe `customerTier` e omite id, telefone e chave S3 | [`contracts-worker/openapi.yaml`](contracts-worker/openapi.yaml) |
| Busca híbrida | BM25 + vetor fundidos por Reciprocal Rank Fusion (k = 60, pesos configuráveis); embeddings determinísticos e offline por padrão, `pgvector` opcional; SQL sempre parametrizado | [`rag_graph_engine/README.md`](rag_graph_engine/README.md) |
| Compose endurecido | Imagens fixas, `mem_limit`, healthchecks, portas só em `127.0.0.1`; teste automatizado do próprio compose | [`docker-compose.yml`](docker-compose.yml), [`infra/tests/test_compose.py`](infra/tests/test_compose.py) |
| Gate de qualidade no CI | Lint sem warnings, build, cobertura >= 90% (JaCoCo `check`, `fail_under`, `thresholds`) e resumo no Step Summary; o próprio workflow tem teste | [`.github/workflows/ci.yml`](.github/workflows/ci.yml), [`infra/tests/test_ci_workflow.py`](infra/tests/test_ci_workflow.py) |

## Arquitetura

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

O portal fala com dois backends independentes. O engine indexa as regras e specs de `domain/features/` e responde busca e grafo; o worker consome eventos de contrato, gera o PDF, cria o envelope no provedor e conclui o fluxo por webhook e reconciliação periódica. Em desenvolvimento, AWS e provedores são simulados por LocalStack e WireMock.

## Stack

| Camada | Tecnologia |
|---|---|
| Worker | Java 21, Spring Boot 3, Maven, JaCoCo |
| Engine | Python 3.12, BM25 + vetor (RRF), `pgvector` |
| Portal | React, TypeScript, Vite, Vitest, ESLint (Node 22.22.2) |
| Infra local | Docker Compose, Postgres (pgvector), Redis, LocalStack (S3, SQS), WireMock |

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

## Estado e limitações

Projeto de portfólio, rodando apenas em ambiente local. Nada foi implantado. CI executado no GitHub Actions: workflow `ci` verde na `main` em 2026-12-17, commit `3dd5dfb`, com os jobs rag_graph_engine (pytest-cov >= 90%), contracts-worker (JaCoCo >= 90%), testes de infraestrutura e portal (lint, build, vitest >= 90%). Os badges de testes e cobertura são estáticos e vêm de medição local de 2026-12-17 (antes da reescrita do histórico; o SHA original não existe mais).

- `GET /contracts` sem autenticação e sem paginação na UI do portal (só a primeira página de 100).
- Dockerfiles do worker e do portal ainda sem build de ponta a ponta validado; Sonar e testes e2e com a stack de pé pendentes.
- Teste de integração com Redis, Postgres e SQS reais (hoje H2 e mocks).
- WireMock não imita a Evolution API; segredo HMAC e senhas do compose são só para desenvolvimento.
- Embeddings padrão são por hash de tokens (determinísticos, sem modelo real); para um modelo real, implemente `EmbeddingProvider`.

## Estrutura

```text
contracts-worker/   worker Java (Spring Boot) e openapi.yaml
rag_graph_engine/   engine Python: busca híbrida, grafo, API
portal/             UI React + TypeScript
domain/features/    specs e regras (contract-signing, rag-governance)
infra/              init.sql, LocalStack, WireMock, testes do compose
docs/adr/           decisões de arquitetura
scripts/            ci_summary.py, bootstrap-dev.sh
```

Decisões: [`docs/adr/`](docs/adr/0001-contrato-de-contratos-e-compose-unico.md).

Autor: Tadeu Sousa.
