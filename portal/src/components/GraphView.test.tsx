import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { GraphView } from './GraphView';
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
});
