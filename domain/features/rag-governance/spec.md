# Feature Spec: RAG Governance & Graphify Knowledge Graph

- **Feature ID**: `rag-governance`
- **Versão**: `1.0.0`
- **Owner**: AI Platform & Architecture
- **Serviços Java**: `ContractSigningService`
- **Tabelas Postgres**: `rag_feature_embeddings`
- **Filas SQS**: `contract-signing-events`
- **Provedores Externos**: `D4Sign`, `DocuSign`

## 1. Objetivo
Garantir que agentes de IA e desenvolvedores consultem regras de negócio e arquitetura por meio de **busca semântica híbrida** (BM25 + vetorial) acoplada a um **grafo de conhecimento estilo Graphify**, reduzindo alucinações e exigindo citação explícita de arquivo, regra e versão.

## 2. Modelo do Grafo Graphify
O motor Python (`rag_graph_engine`) constrói um grafo direcionado ligando:
- `Feature` -> `BusinessRule` (`HAS_RULE`)
- `Feature` -> `JavaService` (`IMPLEMENTED_BY`)
- `JavaService` -> `PostgresTable` (`PERSISTS_TO`)
- `JavaService` -> `SqsQueue` (`CONSUMES_FROM`)
- `JavaService` -> `ContractProvider` (`INTEGRATES_WITH`)

## 3. Critérios de Governança e Citação
- Toda resposta gerada a partir de busca RAG deve citar `source_path`, `rule_id` e `version`.
- Consultas com score abaixo do limiar mínimo configurado devem retornar aviso de baixa confiança em vez de extrapolar regras inexistentes.
