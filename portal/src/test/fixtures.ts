import type { ApiClient } from '../api/client';
import type { Contract, GraphResponse, SearchResponse } from '../api/types';

export const graph: GraphResponse = {
  nodes: [
    { id: 'feature:contracts', type: 'feature', label: 'Contratos', file: 'domain/features/contracts/spec.md' },
    { id: 'rule:penalty', type: 'rule', label: 'Multa contratual', file: 'domain/features/contracts/rules.yaml', version: 'v3', description: 'Enterprise paga 10%.' },
    { id: 'service:worker', type: 'service', label: 'ContractProcessor' },
    { id: 'table:contracts', type: 'table', label: 'contracts' },
  ],
  edges: [
    { source: 'feature:contracts', target: 'rule:penalty', label: 'HAS_RULE' },
    { source: 'rule:penalty', target: 'service:worker' },
    { source: 'service:worker', target: 'table:contracts' },
  ],
};

export const search: SearchResponse = {
  query: 'multa',
  results: [
    { id: 'rule:penalty', title: 'Multa contratual', snippet: 'Enterprise paga 10% de multa.', score: 0.82, bm25: 4.2, vector: 0.71, citation: { file: 'domain/features/contracts/rules.yaml', rule: 'penalty', version: 'v3' } },
  ],
};

export const contracts: Contract[] = [
  { contractNumber: 'CT-001', customer: 'Acme', status: 'SIGNED', externalEnvelopeId: 'env-1', updatedAt: '2026-12-10T10:00:00Z' },
  { contractNumber: 'CT-002', customer: 'Globex', status: 'PENDING', externalEnvelopeId: null, updatedAt: '2026-12-11T10:00:00Z' },
  { contractNumber: 'CT-003', customer: 'Initech', status: 'FAILED', externalEnvelopeId: null, updatedAt: '2026-12-12T10:00:00Z' },
];

export function fakeClient(overrides: Partial<ApiClient> = {}): ApiClient {
  return {
    getGraph: vi.fn().mockResolvedValue(graph),
    getSubgraph: vi.fn().mockResolvedValue(graph),
    search: vi.fn().mockResolvedValue(search),
    getContracts: vi.fn().mockResolvedValue(contracts),
    ...overrides,
  };
}
