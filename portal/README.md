# Portal do Project Brain

Portal React + TypeScript (Vite, TS estrito) que consome a API do `rag_graph_engine`:
grafo de conhecimento, busca semântica e painel de status de contratos.

![Grafo, tema claro](docs/grafo-claro.png)
![Grafo, tema escuro](docs/grafo-escuro.png)
![Busca, tema claro](docs/busca-claro.png)
![Busca, tema escuro](docs/busca-escuro.png)
![Contratos, tema claro](docs/contratos-claro.png)
![Contratos, tema escuro](docs/contratos-escuro.png)
![Busca, mobile (390px)](docs/mobile-busca-claro.png)
![Grafo, mobile (390px)](docs/mobile-grafo-escuro.png)

## Como rodar

```bash
cd portal
npm install   # requer Node ^22.22.2 || ^24.15.0 || >=26 (campo `engines`; exigência do jsdom/vitest; o Dockerfile fixa 22.22.2)
npm run mock   # mock do engine em http://127.0.0.1:8000 (mesma porta do rag_graph_engine real)
npm run dev    # portal em http://localhost:5173 (proxy /api e /contracts-api -> 127.0.0.1:8000)
```

| Comando | Função |
| --- | --- |
| `npm test` | testes Vitest + Testing Library |
| `npm run test:coverage` | cobertura (v8) |
| `npm run lint` | ESLint (typescript-eslint, react-hooks) |
| `npm run build` | `tsc --noEmit` + build de produção |

Variáveis: `VITE_API_BASE_URL` (engine; padrão `/api`, proxy para `127.0.0.1:8000`) e `VITE_CONTRACTS_API_URL`
(contracts-worker; padrão `/contracts-api`, proxy para `CONTRACTS_API_TARGET`, padrão `127.0.0.1:8000`, ou seja, o mock).

## Telas

1. **Grafo**: SVG próprio (sem dependência extra), uma coluna por tipo (Feature, Regra, Serviço, Tabela, Evento, Provedor), filtro por tipo e painel com arquivo e versão da regra ao clicar ou usar Enter/Espaço.
2. **Busca**: pergunta em linguagem natural; resultados com score, BM25, vetor e a citação `citation.text` devolvida pelo engine.
3. **Contratos**: tabela (perfil/tier, não o nome do cliente) com filtro e badge por status (PENDING, SENT, SIGNED, EXPIRED, FAILED).

Todas têm estados de carregando, erro (com "Tentar novamente") e vazio. Tema claro/escuro (respeita `prefers-color-scheme`, persiste em `localStorage`), layout responsivo, navegação por teclado, setas nas abas e link "Ir para o conteúdo".

## Contrato da API

**Engine (`rag_graph_engine`, porta 8000)**: `src/api/types.ts` espelha `rag_graph_engine/openapi.yaml` (branch `feat/phase-3b-hybrid-search`);
uma cópia está em `src/test/openapi.snapshot.yaml` e `src/test/contract.test.ts` valida fixtures e mock contra as chaves `required` dela.
O teste também compara o enum de `node_type` com `NODE_TYPES`, `minimum`/`maximum`/`default` de `top_k` e `depth` com cliente e mock, e os TIPOS dos campos (string/number/array/nullable) em fixtures e mock.
Para atualizar: `git show feat/phase-3b-hybrid-search:rag_graph_engine/openapi.yaml > src/test/openapi.snapshot.yaml` e rode `npm test`.

- `GET /search?q=&top_k=` (`top_k` 1–50, padrão 5): `doc_id`, `feature_id`, `bm25_score`, `vector_score`, `citation {file, rule_id|null, version, text}`.
- `GET /graph` e `GET /graph/subgraph?node=&depth=` (`depth` 1–5, padrão 3): nós com `node_type` (Feature, BusinessRule, JavaService, PostgresTable, SqsQueue, ContractProvider) e `metadata` (Feature: `version, owner, rules_path, spec_path`; BusinessRule: campos da regra + `feature, version, source_path`; demais tipos: `{}`). A UI mostra o arquivo de `file ?? source_path ?? rules_path ?? spec_path` e a descrição de `description ?? title`; arestas com `relation`.
- Erros 400/404 vêm como `{error: string}` e a mensagem aparece na UI.

**Contratos (`contracts-worker`, porta 8080)**: `GET /contracts?page=&size=` (`size` 1–100, padrão 20; ordenação `updatedAt` desc, `contractNumber` asc)
devolve `{items, page, size, totalElements}`; cada item tem `contractNumber, customerTier, status, externalEnvelopeId|null, updatedAt`
(sem id interno, telefone nem chave S3). O contrato está em `contracts-worker/openapi.yaml`, com snapshot em `src/test/contracts.openapi.snapshot.yaml`.
O portal pede a primeira página (`size=100`) e avisa quando `totalElements` é maior. Base separada: `VITE_CONTRACTS_API_URL` (proxy `/contracts-api`).
`contract.test.ts` também compara os dois snapshots com os `openapi.yaml` reais dos serviços (rode os testes com o repositório completo, pois lê `../rag_graph_engine/openapi.yaml` e `../contracts-worker/openapi.yaml`).

## Decisões e limites

- **Imagem (nginx):** o `nginx.conf` expõe só `GET /api/search`, `/api/graph`, `/api/graph/subgraph` e `GET /contracts-api/contracts`; o webhook de assinatura e demais rotas do worker/engine não passam pelo portal.
- **Produção:** `/api` e `/contracts-api` são proxies do servidor de desenvolvimento do Vite. Em produção é preciso configurar proxy reverso próprio (ou `VITE_API_BASE_URL` / `VITE_CONTRACTS_API_URL` apontando para as APIs) e CORS nas APIs.
- **Mobile:** verificação de overflow horizontal em 390px com `npm run check:mobile` (precisa de `npm run mock` e `npm run dev` de pé; `BASE_URL`, `CHROMIUM_PATH` e `SHOTS_DIR` opcionais). No mobile o grafo rola horizontalmente dentro do próprio container, em escala 1:1; rótulos truncados têm o texto completo em `<title>`.
- Layout de grafo em colunas fixas, sem física nem zoom; adequado para dezenas de nós. Para grafos grandes, migrar para `reactflow`.
- `GraphView` carrega o grafo inteiro; `getSubgraph` já existe no cliente mas ainda não é usado pela UI.
- Sem testes e2e automatizados; os screenshots foram gerados com Playwright contra o mock.
