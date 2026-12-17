import type { ApiClient } from '../api/client';
import type { Contract, ContractPage, GraphResponse, SearchResponse } from '../api/types';

export const graph: GraphResponse = {
  nodes: [
    { id: 'feature:contract-signing', node_type: 'Feature', label: 'Contratos', metadata: { version: '1.2.0', owner: 'core-team', rules_path: 'domain/features/contract-signing/rules.yaml', spec_path: null } },
    { id: 'rule:CS-PENALTY-ENTERPRISE', node_type: 'BusinessRule', label: 'Multa contratual', metadata: { id: 'CS-PENALTY-ENTERPRISE', description: 'Enterprise paga 10%.', feature: 'contract-signing', version: '1.2.0', source_path: 'domain/features/contract-signing/rules.yaml' } },
    { id: 'service:worker', node_type: 'JavaService', label: 'ContractProcessor', metadata: {} },
    { id: 'table:contracts', node_type: 'PostgresTable', label: 'contracts', metadata: {} },
  ],
  edges: [
    { source: 'feature:contract-signing', target: 'rule:CS-PENALTY-ENTERPRISE', relation: 'HAS_RULE' },
    { source: 'rule:CS-PENALTY-ENTERPRISE', target: 'service:worker', relation: 'IMPLEMENTED_BY' },
    { source: 'service:worker', target: 'table:contracts', relation: 'WRITES' },
  ],
};

export const search: SearchResponse = {
  query: 'multa',
  results: [
    {
      doc_id: 'rule:CS-PENALTY-ENTERPRISE', feature_id: 'contract-signing', title: 'Multa contratual', snippet: 'Enterprise paga 10% de multa.',
      score: 0.82, bm25_score: 0.9, vector_score: 0.71,
      citation: { file: 'domain/features/contract-signing/rules.yaml', rule_id: 'CS-PENALTY-ENTERPRISE', version: '1.2.0', text: '[domain/features/contract-signing/rules.yaml | rule=CS-PENALTY-ENTERPRISE | v1.2.0]' },
    },
  ],
};

export const contracts: Contract[] = [
  { contractNumber: 'CT-001', customerTier: 'ENTERPRISE', status: 'SIGNED', externalEnvelopeId: 'env-1', updatedAt: '2026-12-10T10:00:00Z' },
  { contractNumber: 'CT-002', customerTier: 'STANDARD', status: 'PENDING', externalEnvelopeId: null, updatedAt: '2026-12-11T10:00:00Z' },
  { contractNumber: 'CT-003', customerTier: 'STANDARD', status: 'FAILED', externalEnvelopeId: null, updatedAt: '2026-12-12T10:00:00Z' },
];

export const contractPage: ContractPage = { items: contracts, page: 0, size: 100, totalElements: contracts.length };

export function fakeClient(overrides: Partial<ApiClient> = {}): ApiClient {
  return {
    getGraph: vi.fn().mockResolvedValue(graph),
    getSubgraph: vi.fn().mockResolvedValue(graph),
    search: vi.fn().mockResolvedValue(search),
    getContracts: vi.fn().mockResolvedValue(contractPage),
    ...overrides,
  };
}
