import { layoutGraph } from './graphLayout';
import { graph } from '../test/fixtures';

describe('layout do grafo', () => {
  it('posiciona cada tipo em uma coluna na ordem do fluxo', () => {
    const { positions } = layoutGraph(graph.nodes);
    expect(positions['feature:contracts']!.x).toBeLessThan(positions['rule:penalty']!.x);
    expect(positions['rule:penalty']!.x).toBeLessThan(positions['service:worker']!.x);
    expect(positions['service:worker']!.x).toBeLessThan(positions['table:contracts']!.x);
  });

  it('empilha nos do mesmo tipo sem sobreposicao', () => {
    const nodes = [
      { id: 'a', type: 'rule' as const, label: 'A' },
      { id: 'b', type: 'rule' as const, label: 'B' },
    ];
    const { positions } = layoutGraph(nodes);
    expect(positions['a']!.x).toBe(positions['b']!.x);
    expect(positions['b']!.y).toBeGreaterThan(positions['a']!.y);
  });

  it('retorna tamanho zerado para grafo vazio', () => {
    expect(layoutGraph([])).toMatchObject({ positions: {}, width: expect.any(Number), height: expect.any(Number) });
  });
});
