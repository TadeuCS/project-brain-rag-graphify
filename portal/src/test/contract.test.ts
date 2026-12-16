import { readFileSync } from 'node:fs';
import { graph, search } from './fixtures';
import { handle } from '../../mock/app.mjs';

// Snapshot de rag_graph_engine/openapi.yaml (branch feat/phase-3b-hybrid-search).
// Parse simples: o arquivo usa `required: [a, b]` em uma linha por schema.
const yaml = readFileSync('src/test/openapi.snapshot.yaml', 'utf8');

function requiredKeys(schema: string): string[] {
  const block = yaml.split(/^ {4}(?=\w+:\s*$)/m).find((b) => b.startsWith(`${schema}:`));
  const m = block?.match(/required: \[([^\]]+)\]/);
  return m ? m[1]!.split(',').map((s) => s.trim()) : [];
}
const nodeTypes = yaml.match(/enum: \[([^\]]+)\]/)![1]!.split(',').map((s) => s.trim());
const keysOf = (o: unknown) => Object.keys(o as object);

describe('contrato openapi do engine', () => {
  it('le as chaves obrigatorias do snapshot', () => {
    expect(requiredKeys('GraphNode')).toEqual(['id', 'node_type', 'label', 'metadata']);
    expect(requiredKeys('Citation')).toEqual(['file', 'rule_id', 'version', 'text']);
  });

  it('fixtures de grafo respeitam GraphNode, GraphEdge e Graph', () => {
    for (const n of graph.nodes) {
      expect(keysOf(n)).toEqual(expect.arrayContaining(requiredKeys('GraphNode')));
      expect(nodeTypes).toContain(n.node_type);
    }
    for (const e of graph.edges) expect(keysOf(e)).toEqual(expect.arrayContaining(requiredKeys('GraphEdge')));
    expect(keysOf(graph)).toEqual(expect.arrayContaining(requiredKeys('Graph')));
  });

  it('fixtures de busca respeitam SearchResult e Citation', () => {
    expect(keysOf(search)).toEqual(expect.arrayContaining(['query', 'results']));
    for (const r of search.results) {
      expect(keysOf(r)).toEqual(expect.arrayContaining(requiredKeys('SearchResult')));
      expect(keysOf(r.citation)).toEqual(expect.arrayContaining(requiredKeys('Citation')));
    }
  });

  it('mock responde /graph, /search e /graph/subgraph no formato do openapi', () => {
    const g = handle('/graph').body as typeof graph;
    for (const n of g.nodes) {
      expect(keysOf(n)).toEqual(expect.arrayContaining(requiredKeys('GraphNode')));
      expect(nodeTypes).toContain(n.node_type);
    }
    for (const e of g.edges) expect(keysOf(e)).toEqual(expect.arrayContaining(requiredKeys('GraphEdge')));

    const s = handle('/search?q=multa').body as typeof search;
    expect(s.results.length).toBeGreaterThan(0);
    for (const r of s.results) {
      expect(keysOf(r)).toEqual(expect.arrayContaining(requiredKeys('SearchResult')));
      expect(keysOf(r.citation)).toEqual(expect.arrayContaining(requiredKeys('Citation')));
    }

    const sub = handle('/graph/subgraph?node=feature:contract-signing&depth=1').body as typeof graph;
    expect(keysOf(sub)).toEqual(expect.arrayContaining(requiredKeys('Graph')));
  });

  it('mock devolve {error} em 400 e 404 como o engine', () => {
    for (const [path, status] of [
      ['/search', 400],
      ['/search?q=a&top_k=0', 400],
      ['/search?q=a&top_k=51', 400],
      ['/graph/subgraph', 400],
      ['/graph/subgraph?node=x&depth=6', 400],
      ['/graph/subgraph?node=nao-existe', 404],
    ] as const) {
      const r = handle(path);
      expect(r.status, path).toBe(status);
      expect(keysOf(r.body)).toEqual(['error']);
    }
  });

  it('mock respeita top_k', () => {
    expect((handle('/search?q=contrat').body as typeof search).results).toHaveLength(2);
    expect((handle('/search?q=contrat&top_k=1').body as typeof search).results).toHaveLength(1);
  });
});
