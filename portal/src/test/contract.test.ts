import { readFileSync } from 'node:fs';
import { contractPage, graph, search } from './fixtures';
import { handle } from '../../mock/app.mjs';
import { createClient } from '../api/client';
import { CONTRACT_STATUSES, NODE_TYPES } from '../api/types';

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

// Limites e defaults dos parametros de query, lidos do snapshot.
function intParam(name: string) {
  const m = yaml.match(new RegExp(`name: ${name},.*?minimum: (\\d+), maximum: (\\d+), default: (\\d+)`));
  if (!m) throw new Error(`parametro ${name} nao encontrado no snapshot`);
  return { min: Number(m[1]), max: Number(m[2]), def: Number(m[3]) };
}

// Tipos das propriedades de cada schema: `nome: {type: string, nullable: true}` ou `{$ref: ...}`.
interface Prop { type?: string; nullable: boolean; ref?: string; itemsRef?: string }
function schemaProps(schema: string): Record<string, Prop> {
  const block = yaml.split(/^ {4}(?=\w+:\s*$)/m).find((b) => b.startsWith(`${schema}:`)) ?? '';
  const props: Record<string, Prop> = {};
  const lines = block.split('\n');
  lines.forEach((line, i) => {
    const flow = line.match(/^ {8}(\w+): \{(.*)\}\s*$/);
    const multi = line.match(/^ {8}(\w+):\s*$/);
    const body = flow ? flow[2]! : multi ? (lines[i + 1] ?? '') : null;
    const name = (flow ?? multi)?.[1];
    if (body === null || !name) return;
    const items = body.match(/items: \{\$ref: "#\/components\/schemas\/(\w+)"/);
    props[name] = {
      type: body.match(/(?:^|[{\s,])type: (\w+)/)?.[1],
      nullable: /nullable: true/.test(body),
      ref: items ? undefined : body.match(/\$ref: "#\/components\/schemas\/(\w+)"/)?.[1],
      itemsRef: items?.[1],
    };
  });
  return props;
}

const kind = (v: unknown) => (Array.isArray(v) ? 'array' : v === null ? 'null' : typeof v);

/** Devolve a lista de violacoes de tipo de `value` contra o schema do snapshot. */
function typeErrors(schema: string, value: unknown, path = schema): string[] {
  const errs: string[] = [];
  for (const [name, p] of Object.entries(schemaProps(schema))) {
    const v = (value as Record<string, unknown>)[name];
    const at = `${path}.${name}`;
    if (v === null) {
      if (!p.nullable) errs.push(`${at}: nulo nao permitido`);
    } else if (p.ref) errs.push(...typeErrors(p.ref, v, at));
    else if (p.type === 'array') {
      if (!Array.isArray(v)) errs.push(`${at}: esperado array`);
      else if (p.itemsRef) v.forEach((it, i) => errs.push(...typeErrors(p.itemsRef!, it, `${at}[${i}]`)));
    } else if (p.type && kind(v) !== (p.type === 'integer' ? 'number' : p.type)) errs.push(`${at}: esperado ${p.type}, veio ${kind(v)}`);
  }
  return errs;
}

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

  it('NODE_TYPES do cliente e igual ao enum de node_type do snapshot', () => {
    expect([...NODE_TYPES]).toEqual(nodeTypes);
  });

  it.each(['top_k', 'depth'])('cliente e mock respeitam minimum, maximum e default de %s', async (name) => {
    const { min, max, def } = intParam(name);
    expect({ min, max, def }).toEqual(name === 'top_k' ? { min: 1, max: 50, def: 5 } : { min: 1, max: 5, def: 3 });
    const urls: string[] = [];
    const fetchImpl = (async (u: string) => (urls.push(u), new Response('{}', { status: 200 }))) as unknown as typeof fetch;
    const client = createClient('', fetchImpl);
    const call = (v?: number) => (name === 'top_k' ? client.search('a', undefined, v) : client.getSubgraph('n', v));
    await call();
    expect(urls[0]).toContain(`${name}=${def}`);
    await call(min);
    await call(max);
    await expect(call(min - 1)).rejects.toThrow(RangeError);
    await expect(call(max + 1)).rejects.toThrow(RangeError);

    const path = (v: number) => (name === 'top_k' ? `/search?q=multa&top_k=${v}` : `/graph/subgraph?node=feature:billing&depth=${v}`);
    expect(handle(path(min)).status).toBe(200);
    expect(handle(path(max)).status).toBe(200);
    expect(handle(path(min - 1)).status).toBe(400);
    expect(handle(path(max + 1)).status).toBe(400);
  });

  it('valida os TIPOS dos campos (nao so as chaves) em fixtures e mock', () => {
    const s = handle('/search?q=multa').body as typeof search;
    expect(typeErrors('Graph', graph)).toEqual([]);
    expect(typeErrors('Graph', handle('/graph').body)).toEqual([]);
    expect(typeErrors('Graph', handle('/graph/subgraph?node=feature:contract-signing&depth=1').body)).toEqual([]);
    for (const r of [...search.results, ...s.results]) expect(typeErrors('SearchResult', r)).toEqual([]);
  });

  it('o verificador de tipos detecta score string, rule_id numerico e nulo indevido', () => {
    const r = structuredClone(search.results[0]!) as unknown as Record<string, unknown>;
    r.score = '0.8';
    (r.citation as Record<string, unknown>).rule_id = 7;
    r.title = null;
    expect(typeErrors('SearchResult', r)).toEqual([
      'SearchResult.title: nulo nao permitido',
      'SearchResult.score: esperado number, veio string',
      'SearchResult.citation.rule_id: esperado string, veio number',
    ]);
    expect(typeErrors('Citation', { file: 'f', rule_id: null, version: '1', text: 't' })).toEqual([]);
  });
});

describe('contrato openapi do contracts-worker', () => {
  const cw = readFileSync('src/test/contracts.openapi.snapshot.yaml', 'utf8');
  const required = (schema: string) => {
    const block = cw.split(/^ {4}(?=\w+:\s*$)/m).find((b) => b.startsWith(`${schema}:`)) ?? '';
    return block.match(/required: \[([^\]]+)\]/)?.[1]!.split(',').map((x) => x.trim()) ?? [];
  };
  const statuses = cw.match(/enum: \[([^\]]+)\]/)![1]!.split(',').map((x) => x.trim());

  it('snapshots do portal sao identicos aos openapi.yaml dos servicos (detecta drift)', () => {
    expect(yaml).toBe(readFileSync('../rag_graph_engine/openapi.yaml', 'utf8'));
    expect(cw).toBe(readFileSync('../contracts-worker/openapi.yaml', 'utf8'));
  });

  it('CONTRACT_STATUSES do cliente e igual ao enum de status do snapshot', () => {
    expect([...CONTRACT_STATUSES]).toEqual(statuses);
  });

  it('fixtures e mock respeitam ContractPage e ContractSummary (chaves e tipos)', () => {
    const mocked = handle('/contracts').body as typeof contractPage;
    for (const page of [contractPage, mocked]) {
      expect(keysOf(page).sort()).toEqual([...required('ContractPage')].sort());
      expect(page.items.length).toBeGreaterThan(0);
      for (const c of page.items) {
        expect(keysOf(c).sort()).toEqual([...required('ContractSummary')].sort());
        expect(statuses).toContain(c.status);
        expect(typeof c.customerTier).toBe('string');
        expect(c.externalEnvelopeId === null || typeof c.externalEnvelopeId === 'string').toBe(true);
        expect(Number.isNaN(Date.parse(c.updatedAt))).toBe(false);
      }
    }
  });

  it('mock valida page e size como o worker (size 1..100)', () => {
    expect(handle('/contracts?size=100').status).toBe(200);
    for (const q of ['size=0', 'size=101', 'page=-1', 'size=abc']) {
      const r = handle(`/contracts?${q}`);
      expect(r.status, q).toBe(400);
      expect(keysOf(r.body)).toEqual(['error']);
    }
    expect((handle('/contracts?size=2').body as typeof contractPage).items).toHaveLength(2);
  });
});
