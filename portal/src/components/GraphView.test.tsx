import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { GraphView } from './GraphView';
import type { GraphNode } from '../api/types';
import { fakeClient } from '../test/fixtures';

describe('visao do grafo de conhecimento', () => {
  it('mostra carregando e depois os nos', async () => {
    render(<GraphView client={fakeClient()} />);
    expect(screen.getByRole('status')).toHaveTextContent(/carregando/i);
    expect(await screen.findByRole('button', { name: /Multa contratual/ })).toBeInTheDocument();
  });

  it('mostra erro com opcao de tentar novamente', async () => {
    const getGraph = vi.fn().mockRejectedValueOnce(new Error('boom')).mockResolvedValue({ nodes: [], edges: [] });
    render(<GraphView client={fakeClient({ getGraph })} />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/boom/);
    await userEvent.click(screen.getByRole('button', { name: /tentar novamente/i }));
    expect(await screen.findByText(/nenhum n[oó]/i)).toBeInTheDocument();
    expect(getGraph).toHaveBeenCalledTimes(2);
  });

  it('mostra estado vazio quando nao ha nos', async () => {
    render(<GraphView client={fakeClient({ getGraph: vi.fn().mockResolvedValue({ nodes: [], edges: [] }) })} />);
    expect(await screen.findByText(/nenhum n[oó]/i)).toBeInTheDocument();
  });

  it('filtra por tipo de no', async () => {
    render(<GraphView client={fakeClient()} />);
    await screen.findByRole('button', { name: /ContractProcessor/ });
    await userEvent.click(screen.getByRole('checkbox', { name: /servi[cç]o/i }));
    expect(screen.queryByRole('button', { name: /ContractProcessor/ })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Multa contratual/ })).toBeInTheDocument();
  });

  it('exibe regra, arquivo e versao ao clicar em um no', async () => {
    render(<GraphView client={fakeClient()} />);
    await userEvent.click(await screen.findByRole('button', { name: /Multa contratual/ }));
    const panel = screen.getByRole('complementary', { name: /detalhes/i });
    expect(panel).toHaveTextContent('domain/features/contract-signing/rules.yaml');
    expect(panel).toHaveTextContent('1.2.0');
    expect(panel).toHaveTextContent('Enterprise paga 10%.');
  });

  it('escala o SVG para caber na largura do container', async () => {
    render(<GraphView client={fakeClient()} />);
    await screen.findByRole('button', { name: /Multa contratual/ });
    const svg = document.querySelector('svg')!;
    expect(svg).toHaveAttribute('viewBox');
    expect(svg).not.toHaveAttribute('width');
  });

  it('seleciona no pelo teclado', async () => {
    render(<GraphView client={fakeClient()} />);
    const node = await screen.findByRole('button', { name: /Multa contratual/ });
    node.focus();
    await userEvent.keyboard('{Enter}');
    await waitFor(() => expect(screen.getByRole('complementary', { name: /detalhes/i })).toHaveTextContent('1.2.0'));
  });

  const selectNode = async (node: GraphNode) => {
    const getGraph = vi.fn().mockResolvedValue({ nodes: [node], edges: [] });
    render(<GraphView client={fakeClient({ getGraph })} />);
    await userEvent.click(await screen.findByRole('button', { name: new RegExp(node.label) }));
    return screen.getByRole('complementary', { name: /detalhes/i });
  };

  it('mostra o arquivo vindo de source_path em regra de negocio do engine', async () => {
    const panel = await selectNode({
      id: 'rule:R1', node_type: 'BusinessRule', label: 'Regra R1',
      metadata: { id: 'R1', title: 'Titulo da regra', feature: 'billing', version: '2.0.0', source_path: 'domain/billing/rules.yaml' },
    });
    expect(panel).toHaveTextContent('domain/billing/rules.yaml');
    expect(panel).toHaveTextContent('Titulo da regra');
  });

  it('mostra rules_path em feature do engine', async () => {
    const panel = await selectNode({
      id: 'feature:f', node_type: 'Feature', label: 'Feature F',
      metadata: { version: '1.0.0', owner: 'time', rules_path: 'domain/f/rules.yaml', spec_path: null },
    });
    expect(panel).toHaveTextContent('domain/f/rules.yaml');
  });

  it('usa spec_path quando so ele existe', async () => {
    const panel = await selectNode({ id: 'feature:g', node_type: 'Feature', label: 'Feature G', metadata: { spec_path: 'domain/g/spec.md' } });
    expect(panel).toHaveTextContent('domain/g/spec.md');
  });

  it('mostra traco quando o no nao tem nenhuma chave de arquivo', async () => {
    const panel = await selectNode({ id: 'service:s', node_type: 'JavaService', label: 'Servico S', metadata: {} });
    expect(panel.querySelector('code')).toBeNull();
    expect(panel).not.toHaveTextContent(/descrição/i);
    expect(panel.textContent?.match(/—/g)).toHaveLength(2);
  });

  it('adiciona title com o texto completo ao rotulo do no', async () => {
    const label = 'Um rotulo bem comprido que sera truncado';
    await selectNode({ id: 'x', node_type: 'Feature', label, metadata: {} });
    expect(document.querySelector('g.node title')).toHaveTextContent(label);
  });
});
