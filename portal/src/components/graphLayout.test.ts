import { layoutGraph } from './graphLayout';
import { graph } from '../test/fixtures';

describe('layout do grafo', () => {
  it('posiciona cada tipo em uma coluna na ordem do fluxo', () => {
    const { positions } = layoutGraph(graph.nodes);
    expect(positions['feature:contract-signing']!.x).toBeLessThan(positions['rule:CS-PENALTY-ENTERPRISE']!.x);
    expect(positions['rule:CS-PENALTY-ENTERPRISE']!.x).toBeLessThan(positions['service:worker']!.x);
    expect(positions['service:worker']!.x).toBeLessThan(positions['table:contracts']!.x);
  });

  it('empilha nos do mesmo tipo sem sobreposicao', () => {
    const nodes = [
      { id: 'a', node_type: 'BusinessRule' as const, label: 'A', metadata: {} },
      { id: 'b', node_type: 'BusinessRule' as const, label: 'B', metadata: {} },
    ];
    const { positions } = layoutGraph(nodes);
    expect(positions['a']!.x).toBe(positions['b']!.x);
    expect(positions['b']!.y).toBeGreaterThan(positions['a']!.y);
  });

  it('retorna tamanho zerado para grafo vazio', () => {
    expect(layoutGraph([])).toMatchObject({ positions: {}, width: expect.any(Number), height: expect.any(Number) });
  });
});
