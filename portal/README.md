# Portal do Project Brain

Portal React + TypeScript (Vite, TS estrito) que consome a API do `rag_graph_engine`:
grafo de conhecimento, busca semântica e painel de status de contratos.

![Grafo, tema claro](docs/grafo-claro.png)
![Busca, tema escuro](docs/busca-escuro.png)
![Contratos, tema escuro](docs/contratos-escuro.png)

## Como rodar

```bash
cd portal
npm install
npm run mock   # API mock em http://localhost:8787
npm run dev    # portal em http://localhost:5173 (proxy /api -> mock)
```

| Comando | Função |
| --- | --- |
| `npm test` | testes Vitest + Testing Library |
| `npm run test:coverage` | cobertura (v8) |
| `npm run lint` | ESLint (typescript-eslint, react-hooks) |
| `npm run build` | `tsc --noEmit` + build de produção |

Para apontar para o engine real, defina `VITE_API_BASE_URL` (padrão `/api`).

## Telas

1. **Grafo**: SVG próprio (sem dependência extra), uma coluna por tipo (Feature, Regra, Serviço, Tabela, Evento, Provedor), filtro por tipo e painel com arquivo e versão da regra ao clicar ou usar Enter/Espaço.
2. **Busca**: pergunta em linguagem natural; resultados com score, BM25, vetor e citação `[arquivo | regra | versão]`.
3. **Contratos**: tabela com filtro e badge por status (PENDING, SENT, SIGNED, EXPIRED, FAILED).

Todas têm estados de carregando, erro (com "Tentar novamente") e vazio. Tema claro/escuro (respeita `prefers-color-scheme`, persiste em `localStorage`), layout responsivo, navegação por teclado, setas nas abas e link "Ir para o conteúdo".

## Contrato da API

Tipos em `src/api/types.ts`; endpoints: `GET /search?q=`, `GET /graph`, `GET /graph/subgraph?node=&depth=`.
O contrato é inicial e deve ser reconciliado com `rag_graph_engine/openapi.yaml` (branch 3b) na integração.
`GET /contracts` ainda não existe no backend: hoje só o mock o fornece (o `contracts-worker` precisará expô-lo).

## Decisões e limites

- Layout de grafo em colunas fixas, sem física nem zoom; adequado para dezenas de nós. Para grafos grandes, migrar para `reactflow`.
- `GraphView` carrega o grafo inteiro; `getSubgraph` já existe no cliente mas ainda não é usado pela UI.
- Sem testes e2e automatizados; os screenshots foram gerados com Playwright contra o mock.
