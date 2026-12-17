// Mock local (stdlib) que imita o rag_graph_engine real (porta 8000) conforme openapi.yaml da 3b.
// `/contracts` e do contracts-worker (contracts-worker/openapi.yaml), servido aqui so para dev.

// Chaves reais do graph_builder da 3b: Feature {version, owner, rules_path, spec_path}; BusinessRule {...regra, feature, version, source_path}.
const featureMeta = (feature, version) => ({ version, owner: 'core-team', rules_path: `domain/features/${feature}/rules.yaml`, spec_path: `domain/features/${feature}/spec.md` });
const ruleMeta = (feature, version, id, description) => ({ id, description, feature, version, source_path: `domain/features/${feature}/rules.yaml` });
export const nodes = [
  { id: 'feature:contract-signing', node_type: 'Feature', label: 'Assinatura de contratos', metadata: featureMeta('contract-signing', '1.2.0') },
  { id: 'feature:billing', node_type: 'Feature', label: 'Cobrança', metadata: featureMeta('billing', '1.0.0') },
  { id: 'rule:CS-PENALTY-ENTERPRISE', node_type: 'BusinessRule', label: 'Multa contratual Enterprise', metadata: ruleMeta('contract-signing', '1.2.0', 'CS-PENALTY-ENTERPRISE', 'Cliente Enterprise paga multa de 10% do valor restante.') },
  { id: 'rule:CS-EXPIRY', node_type: 'BusinessRule', label: 'Expiração em 30 dias', metadata: ruleMeta('contract-signing', '1.1.0', 'CS-EXPIRY', 'Contratos sem assinatura expiram em 30 dias.') },
  { id: 'rule:BL-LATE-FEE', node_type: 'BusinessRule', label: 'Juros por atraso', metadata: ruleMeta('billing', '1.0.0', 'BL-LATE-FEE', 'Juros de 1% ao mês.') },
  { id: 'service:ContractProcessor', node_type: 'JavaService', label: 'ContractProcessor', metadata: {} },
  { id: 'service:ContractReconciler', node_type: 'JavaService', label: 'ContractReconciler', metadata: {} },
  { id: 'table:contracts', node_type: 'PostgresTable', label: 'contracts', metadata: {} },
  { id: 'table:idempotency_keys', node_type: 'PostgresTable', label: 'idempotency_keys', metadata: {} },
  { id: 'queue:contract-created', node_type: 'SqsQueue', label: 'contract-created (SQS)', metadata: {} },
  { id: 'provider:d4sign', node_type: 'ContractProvider', label: 'D4Sign Sandbox', metadata: {} },
];
export const edges = [
  ['feature:contract-signing', 'rule:CS-PENALTY-ENTERPRISE', 'HAS_RULE'], ['feature:contract-signing', 'rule:CS-EXPIRY', 'HAS_RULE'],
  ['feature:billing', 'rule:BL-LATE-FEE', 'HAS_RULE'], ['rule:CS-PENALTY-ENTERPRISE', 'service:ContractProcessor', 'IMPLEMENTED_BY'],
  ['rule:CS-EXPIRY', 'service:ContractReconciler', 'IMPLEMENTED_BY'], ['rule:BL-LATE-FEE', 'service:ContractProcessor', 'IMPLEMENTED_BY'],
  ['service:ContractProcessor', 'table:contracts', 'WRITES'], ['service:ContractProcessor', 'table:idempotency_keys', 'WRITES'],
  ['service:ContractReconciler', 'table:contracts', 'READS'], ['table:contracts', 'queue:contract-created', 'PUBLISHES'],
  ['queue:contract-created', 'provider:d4sign', 'CONSUMED_BY'],
].map(([source, target, relation]) => ({ source, target, relation }));

export const contracts = [
  ['CT-1001', 'ENTERPRISE', 'SIGNED', 'env-8f21'], ['CT-1002', 'STANDARD', 'SENT', 'env-8f22'],
  ['CT-1003', 'STANDARD', 'PENDING', null], ['CT-1004', 'ENTERPRISE', 'EXPIRED', 'env-8f19'],
  ['CT-1005', 'STANDARD', 'FAILED', null], ['CT-1006', 'ENTERPRISE', 'SIGNED', 'env-8f30'],
].map(([contractNumber, customerTier, status, externalEnvelopeId], i) => ({
  contractNumber, customerTier, status, externalEnvelopeId, updatedAt: `2026-12-${String(10 + i).padStart(2, '0')}T14:30:00Z`,
}));

const intParam = (raw, def, min, max) => {
  if (raw === null) return def;
  const n = Number(raw);
  return Number.isInteger(n) && n >= min && n <= max ? n : null;
};

function search(q, topK) {
  const terms = q.toLowerCase().split(/\s+/).filter(Boolean);
  return nodes
    .filter((n) => n.node_type === 'BusinessRule')
    .map((n) => ({ n, hits: terms.filter((t) => `${n.label} ${n.metadata.description} ${n.id}`.toLowerCase().includes(t)).length }))
    .filter((r) => r.hits > 0)
    .sort((a, b) => b.hits - a.hits)
    .slice(0, topK)
    .map(({ n, hits }) => {
      const ruleId = n.id.split(':')[1];
      return {
        doc_id: n.id, feature_id: edges.find((e) => e.target === n.id && e.relation === 'HAS_RULE').source.split(':')[1],
        title: n.label, snippet: n.metadata.description,
        score: Math.min(1, hits / 3), bm25_score: Math.min(1, hits / 2), vector_score: Math.min(1, 0.4 + hits * 0.15),
        citation: { file: n.metadata.source_path, rule_id: ruleId, version: n.metadata.version, text: `[${n.metadata.source_path} | rule=${ruleId} | v${n.metadata.version}]` },
      };
    });
}

function subgraph(id, depth) {
  const keep = new Set([id]);
  for (let d = 0; d < depth; d++)
    for (const e of edges) {
      if (keep.has(e.source)) keep.add(e.target);
      if (keep.has(e.target)) keep.add(e.source);
    }
  return { nodes: nodes.filter((n) => keep.has(n.id)), edges: edges.filter((e) => keep.has(e.source) && keep.has(e.target)) };
}

/** Roteia um caminho (com query) e devolve `{ status, body }`. Erros seguem `{ error: string }`. */
export function handle(pathAndQuery) {
  const url = new URL(pathAndQuery, 'http://localhost');
  const p = url.searchParams;
  if (url.pathname === '/graph') return { status: 200, body: { nodes, edges } };
  if (url.pathname === '/graph/subgraph') {
    const node = p.get('node');
    if (!node) return { status: 400, body: { error: 'parametro node obrigatorio' } };
    const depth = intParam(p.get('depth'), 3, 1, 5);
    if (depth === null) return { status: 400, body: { error: 'depth deve ser inteiro entre 1 e 5' } };
    if (!nodes.some((n) => n.id === node)) return { status: 404, body: { error: `no nao encontrado: ${node}` } };
    return { status: 200, body: subgraph(node, depth) };
  }
  if (url.pathname === '/search') {
    const q = p.get('q');
    if (!q || !q.trim()) return { status: 400, body: { error: 'parametro q obrigatorio' } };
    const topK = intParam(p.get('top_k'), 5, 1, 50);
    if (topK === null) return { status: 400, body: { error: 'top_k deve ser inteiro entre 1 e 50' } };
    return { status: 200, body: { query: q, results: search(q, topK) } };
  }
  if (url.pathname === '/contracts') {
    const page = intParam(p.get('page'), 0, 0, Number.MAX_SAFE_INTEGER);
    const size = intParam(p.get('size'), 20, 1, 100);
    if (page === null || size === null) return { status: 400, body: { error: 'page must be >= 0 and size between 1 and 100' } };
    const ordered = [...contracts].sort((a, b) => b.updatedAt.localeCompare(a.updatedAt) || a.contractNumber.localeCompare(b.contractNumber));
    return { status: 200, body: { items: ordered.slice(page * size, page * size + size), page, size, totalElements: contracts.length } };
  }
  return { status: 404, body: { error: 'not found' } };
}
