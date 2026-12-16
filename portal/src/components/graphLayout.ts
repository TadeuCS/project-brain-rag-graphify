import { NODE_TYPES, type GraphNode, type NodeType } from '../api/types';

export const NODE_ORDER: readonly NodeType[] = NODE_TYPES;
export const NODE_LABELS: Record<NodeType, string> = {
  Feature: 'Feature',
  BusinessRule: 'Regra',
  JavaService: 'Serviço',
  PostgresTable: 'Tabela',
  SqsQueue: 'Fila SQS',
  ContractProvider: 'Provedor',
};
export const NODE_W = 150;
export const NODE_H = 40;
const COL_GAP = 70;
const ROW_GAP = 18;
const PAD = 20;

/** Uma coluna por tipo, na ordem do fluxo Feature -> ... -> Provedor. */
export function layoutGraph(nodes: GraphNode[]) {
  const positions: Record<string, { x: number; y: number }> = {};
  const rows: Record<string, number> = {};
  let maxRows = 0;
  for (const n of nodes) {
    const col = NODE_ORDER.indexOf(n.node_type);
    const row = (rows[n.node_type] = (rows[n.node_type] ?? -1) + 1);
    maxRows = Math.max(maxRows, row + 1);
    positions[n.id] = { x: PAD + col * (NODE_W + COL_GAP), y: PAD + row * (NODE_H + ROW_GAP) };
  }
  return {
    positions,
    width: PAD * 2 + NODE_ORDER.length * NODE_W + (NODE_ORDER.length - 1) * COL_GAP,
    height: PAD * 2 + Math.max(maxRows, 1) * (NODE_H + ROW_GAP),
  };
}
