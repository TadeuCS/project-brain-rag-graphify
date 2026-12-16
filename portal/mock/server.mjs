// Servidor mock local (stdlib) que imita o contrato do rag_graph_engine para desenvolvimento.
import { createServer } from 'node:http';

const nodes = [
  { id: 'feature:contracts', type: 'feature', label: 'Contratos', file: 'domain/features/contracts/spec.md' },
  { id: 'feature:billing', type: 'feature', label: 'Cobrança', file: 'domain/features/billing/spec.md' },
  { id: 'rule:penalty', type: 'rule', label: 'Multa contratual', file: 'domain/features/contracts/rules.yaml', version: 'v3', description: 'Cliente Enterprise paga multa de 10% do valor restante.' },
  { id: 'rule:expiry', type: 'rule', label: 'Expiração em 30 dias', file: 'domain/features/contracts/rules.yaml', version: 'v2', description: 'Contratos sem assinatura expiram em 30 dias.' },
  { id: 'rule:late-fee', type: 'rule', label: 'Juros por atraso', file: 'domain/features/billing/rules.yaml', version: 'v1', description: 'Juros de 1% ao mês.' },
  { id: 'service:processor', type: 'service', label: 'ContractProcessor' },
  { id: 'service:reconciler', type: 'service', label: 'ContractReconciler' },
  { id: 'table:contracts', type: 'table', label: 'contracts' },
  { id: 'table:idempotency', type: 'table', label: 'idempotency_keys' },
  { id: 'event:contract-created', type: 'event', label: 'ContractCreated (SQS)' },
  { id: 'provider:d4sign', type: 'provider', label: 'D4Sign Sandbox' },
];
const edges = [
  ['feature:contracts', 'rule:penalty'], ['feature:contracts', 'rule:expiry'], ['feature:billing', 'rule:late-fee'],
  ['rule:penalty', 'service:processor'], ['rule:expiry', 'service:reconciler'], ['rule:late-fee', 'service:processor'],
  ['service:processor', 'table:contracts'], ['service:processor', 'table:idempotency'], ['service:reconciler', 'table:contracts'],
  ['table:contracts', 'event:contract-created'], ['event:contract-created', 'provider:d4sign'],
].map(([source, target]) => ({ source, target }));

const contracts = [
  ['CT-1001', 'Acme Ltda', 'SIGNED', 'env-8f21'], ['CT-1002', 'Globex SA', 'SENT', 'env-8f22'],
  ['CT-1003', 'Initech', 'PENDING', null], ['CT-1004', 'Umbrella Corp', 'EXPIRED', 'env-8f19'],
  ['CT-1005', 'Hooli', 'FAILED', null], ['CT-1006', 'Stark Industries', 'SIGNED', 'env-8f30'],
].map(([contractNumber, customer, status, externalEnvelopeId], i) => ({
  contractNumber, customer, status, externalEnvelopeId, updatedAt: `2026-12-${String(10 + i).padStart(2, '0')}T14:30:00Z`,
}));

const search = (q) => {
  const terms = q.toLowerCase().split(/\s+/).filter(Boolean);
  return nodes
    .filter((n) => n.type === 'rule')
    .map((n) => {
      const text = `${n.label} ${n.description}`.toLowerCase();
      const hits = terms.filter((t) => text.includes(t)).length;
      return { n, hits };
    })
    .filter((r) => r.hits > 0)
    .map(({ n, hits }) => ({
      id: n.id, title: n.label, snippet: n.description,
      score: Math.min(1, hits / 3), bm25: hits * 1.4, vector: Math.min(1, 0.4 + hits * 0.15),
      citation: { file: n.file, rule: n.id.split(':')[1], version: n.version },
    }));
};

function subgraph(id, depth) {
  const keep = new Set([id]);
  for (let d = 0; d < depth; d++)
    for (const e of edges) {
      if (keep.has(e.source)) keep.add(e.target);
      if (keep.has(e.target)) keep.add(e.source);
    }
  return { nodes: nodes.filter((n) => keep.has(n.id)), edges: edges.filter((e) => keep.has(e.source) && keep.has(e.target)) };
}

const server = createServer((req, res) => {
  const url = new URL(req.url ?? '/', 'http://localhost');
  const send = (body, status = 200) => {
    res.writeHead(status, { 'Content-Type': 'application/json', 'Access-Control-Allow-Origin': '*' });
    res.end(JSON.stringify(body));
  };
  if (url.pathname === '/graph') return send({ nodes, edges });
  if (url.pathname === '/graph/subgraph') return send(subgraph(url.searchParams.get('node') ?? '', Number(url.searchParams.get('depth') ?? 1)));
  if (url.pathname === '/search') return send({ query: url.searchParams.get('q') ?? '', results: search(url.searchParams.get('q') ?? '') });
  if (url.pathname === '/contracts') return send(contracts);
  send({ error: 'not found' }, 404);
});

server.listen(Number(process.env.PORT ?? 8787), () => console.log('mock API em http://localhost:' + (process.env.PORT ?? 8787)));
