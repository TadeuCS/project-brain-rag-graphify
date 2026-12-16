# rag_graph_engine

Busca híbrida (BM25 + vetor, fusão RRF) e grafo de conhecimento (Graphify) sobre `domain/features/*/rules.yaml` e `spec.md`.

## Componentes (`src/`)

| Módulo | Função |
|---|---|
| `embeddings.py` | `EmbeddingProvider` e `HashingEmbeddingProvider` (hash de tokens, 384 dims, offline e determinístico). Para um modelo real, herde `EmbeddingProvider` e implemente `embed()`. |
| `vector_store.py` | `VectorStore` com `InMemoryVectorStore` e `PgVectorStore` (psycopg, tabela `rag_feature_embeddings`, consulta por `<=>`). SQL sempre parametrizado. |
| `semantic_search.py` | BM25 + busca vetorial fundidos por Reciprocal Rank Fusion com pesos configuráveis. |
| `graph_builder.py` | Grafo Feature -> Regra -> Serviço Java -> Tabela -> Evento SQS -> Provedor. |
| `indexer.py` | CLI de indexação idempotente (hash SHA-256 do conteúdo). |
| `api.py` | API HTTP (stdlib). Contrato em [`openapi.yaml`](openapi.yaml). |

## Fusão híbrida (RRF)

`score(d) = soma_i peso_i / (k + posição_i(d))`, com `k = 60`, pesos padrão BM25 0,45 e vetor 0,55
(`HybridSemanticSearchEngine(bm25_weight=..., vector_weight=..., rrf_k=...)`). O score exposto é normalizado
pelo máximo possível (posição 1 nas duas listas = 1,0).

## Grafo e `rules.yaml`

Cada regra pode declarar `service`, `table`, `event` e `provider`, gerando as arestas
`ENFORCED_BY`, `READS_WRITES`, `EMITS_EVENT` e `USES_PROVIDER`. Regra sem `service` continua ligada a todos
os serviços da feature (comportamento anterior).

## Executar

```bash
# testes (a partir de rag_graph_engine/)
pip install -r requirements.txt pytest-cov && python -m pytest --cov=src

# indexador (a partir da raiz do repositório); sem DSN indexa em memória
python -m rag_graph_engine.indexer --features-dir domain/features
DATABASE_URL=postgresql://user:pass@localhost:5432/db python -m rag_graph_engine.indexer

# API
python rag_graph_engine/src/api.py --features-dir domain/features --port 8000
curl 'localhost:8000/search?q=multa+enterprise&top_k=3'
curl 'localhost:8000/graph/subgraph?node=feature:contract-signing&depth=2'
```

O `infra/postgres/init.sql` ganhou `doc_id` (único) e `content_hash` em `rag_feature_embeddings`, mais um
índice HNSW de cosseno. Em bancos já criados, aplique as colunas com `ALTER TABLE` manualmente.

## Avaliação

`tests/test_evaluation.py` traz 8 perguntas com a regra esperada (top-3 obrigatório, top-1 em pelo menos 75%).
