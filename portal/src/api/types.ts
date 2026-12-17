// Tipos de /search, /graph e /graph/subgraph espelham rag_graph_engine/openapi.yaml (branch feat/phase-3b-hybrid-search).
// Snapshot do contrato: src/test/openapi.snapshot.yaml (validado por src/test/contract.test.ts).
// `Contract` e `GET /contracts` pertencem ao contracts-worker (base separada: VITE_CONTRACTS_API_URL, proxy /contracts-api).

export const NODE_TYPES = ['Feature', 'BusinessRule', 'JavaService', 'PostgresTable', 'SqsQueue', 'ContractProvider'] as const;
export type NodeType = (typeof NODE_TYPES)[number];

export interface GraphNode {
  id: string;
  node_type: NodeType;
  label: string;
  metadata: Record<string, unknown>;
}

/** Le um campo textual de `metadata` sem asserts de tipo; ignora valores nao-string ou vazios (ex.: `spec_path: null`). */
export function metaText(node: GraphNode, key: string): string | undefined {
  const v = node.metadata[key];
  return typeof v === 'string' && v ? v : undefined;
}

/** Primeira chave textual presente, na ordem dada. */
function firstMeta(node: GraphNode, keys: readonly string[]): string | undefined {
  for (const k of keys) {
    const v = metaText(node, k);
    if (v) return v;
  }
  return undefined;
}

// Chaves reais do graph_builder da 3b: BusinessRule {...regra, feature, version, source_path}; Feature {version, owner, rules_path, spec_path}.
export const nodeFile = (node: GraphNode) => firstMeta(node, ['file', 'source_path', 'rules_path', 'spec_path']);
export const nodeDescription = (node: GraphNode) => firstMeta(node, ['description', 'title']);

export interface GraphEdge {
  source: string;
  target: string;
  relation: string;
}

export interface GraphResponse {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface Citation {
  file: string;
  rule_id: string | null;
  version: string;
  text: string;
}

export interface SearchResult {
  doc_id: string;
  feature_id: string;
  title: string;
  snippet: string;
  score: number;
  bm25_score: number;
  vector_score: number;
  citation: Citation;
}

export interface SearchResponse {
  query: string;
  results: SearchResult[];
}

export const CONTRACT_STATUSES = ['PENDING', 'SENT', 'SIGNED', 'EXPIRED', 'FAILED'] as const;
export type ContractStatus = (typeof CONTRACT_STATUSES)[number];

export function isContractStatus(v: string): v is ContractStatus {
  return CONTRACT_STATUSES.some((s) => s === v);
}

// Espelha contracts-worker/openapi.yaml (ContractSummary, ContractPage); snapshot em src/test/contracts.openapi.snapshot.yaml.
export interface Contract {
  contractNumber: string;
  customerTier: string;
  status: ContractStatus;
  externalEnvelopeId: string | null;
  updatedAt: string;
}

export interface ContractPage {
  items: Contract[];
  page: number;
  size: number;
  totalElements: number;
}
