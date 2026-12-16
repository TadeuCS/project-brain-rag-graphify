// Contrato inicial; deve acompanhar rag_graph_engine/openapi.yaml (branch 3b).
export type NodeType = 'feature' | 'rule' | 'service' | 'table' | 'event' | 'provider';

export interface GraphNode {
  id: string;
  type: NodeType;
  label: string;
  file?: string;
  version?: string;
  description?: string;
}

export interface GraphEdge {
  source: string;
  target: string;
  label?: string;
}

export interface GraphResponse {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface Citation {
  file: string;
  rule: string;
  version: string;
}

export interface SearchResult {
  id: string;
  title: string;
  snippet: string;
  score: number;
  bm25: number;
  vector: number;
  citation: Citation;
}

export interface SearchResponse {
  query: string;
  results: SearchResult[];
}

export const CONTRACT_STATUSES = ['PENDING', 'SENT', 'SIGNED', 'EXPIRED', 'FAILED'] as const;
export type ContractStatus = (typeof CONTRACT_STATUSES)[number];

// Endpoint /contracts ainda nao existe no engine; fornecido apenas pelo mock.
export interface Contract {
  contractNumber: string;
  customer: string;
  status: ContractStatus;
  externalEnvelopeId: string | null;
  updatedAt: string;
}
