import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { App } from './App';
import { fakeClient } from './test/fixtures';

beforeEach(() => {
  localStorage.clear();
  delete document.documentElement.dataset.theme;
});
afterEach(() => vi.restoreAllMocks());

const tab = (name: RegExp) => screen.getByRole('tab', { name });

describe('portal', () => {
  it('navega entre as abas', async () => {
    render(<App client={fakeClient()} />);
    expect(tab(/grafo/i)).toHaveAttribute('aria-selected', 'true');
    await userEvent.click(tab(/contratos/i));
    expect(await screen.findByText('CT-001')).toBeInTheDocument();
    await userEvent.click(tab(/busca/i));
    expect(screen.getByRole('searchbox')).toBeInTheDocument();
  });

  it('liga cada aba ao seu painel com aria-controls e aria-labelledby', async () => {
    render(<App client={fakeClient()} />);
    await userEvent.click(tab(/busca/i));
    const panel = screen.getByRole('tabpanel');
    expect(tab(/busca/i)).toHaveAttribute('aria-controls', panel.id);
    expect(panel).toHaveAttribute('aria-labelledby', tab(/busca/i).id);
    for (const t of screen.getAllByRole('tab')) expect(document.getElementById(t.getAttribute('aria-controls')!)).not.toBeNull();
  });

  it('move entre abas com setas, Home e End', async () => {
    render(<App client={fakeClient()} />);
    tab(/grafo/i).focus();
    await userEvent.keyboard('{ArrowRight}');
    expect(tab(/busca/i)).toHaveAttribute('aria-selected', 'true');
    expect(tab(/busca/i)).toHaveFocus();
    await userEvent.keyboard('{End}');
    expect(tab(/contratos/i)).toHaveAttribute('aria-selected', 'true');
    await userEvent.keyboard('{ArrowRight}');
    expect(tab(/grafo/i)).toHaveAttribute('aria-selected', 'true');
    await userEvent.keyboard('{ArrowLeft}');
    expect(tab(/contratos/i)).toHaveAttribute('aria-selected', 'true');
    await userEvent.keyboard('{Home}');
    expect(tab(/grafo/i)).toHaveAttribute('aria-selected', 'true');
    expect(tab(/grafo/i)).toHaveFocus();
  });

  it('alterna o tema claro e escuro e persiste a escolha', async () => {
    localStorage.setItem('theme', 'light');
    render(<App client={fakeClient()} />);
    expect(document.documentElement.dataset.theme).toBe('light');
    await userEvent.click(screen.getByRole('button', { name: /tema/i }));
    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(localStorage.getItem('theme')).toBe('dark');
    await userEvent.click(screen.getByRole('button', { name: /tema/i }));
    expect(document.documentElement.dataset.theme).toBe('light');
    expect(localStorage.getItem('theme')).toBe('light');
  });

  it('ignora valor invalido guardado e usa prefers-color-scheme', () => {
    localStorage.setItem('theme', 'neon');
    vi.stubGlobal('matchMedia', () => ({ matches: true }));
    render(<App client={fakeClient()} />);
    expect(document.documentElement.dataset.theme).toBe('dark');
    vi.unstubAllGlobals();
  });

  it('funciona sem matchMedia', () => {
    vi.stubGlobal('matchMedia', undefined);
    render(<App client={fakeClient()} />);
    expect(document.documentElement.dataset.theme).toBe('light');
    vi.unstubAllGlobals();
  });

  it('funciona quando localStorage lanca (modo privado)', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('bloqueado');
    });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('bloqueado');
    });
    render(<App client={fakeClient()} />);
    await userEvent.click(screen.getByRole('button', { name: /tema/i }));
    expect(document.documentElement.dataset.theme).toBe('dark');
  });

  it('mostra fallback quando uma tela quebra, sem derrubar o portal', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const client = fakeClient({
      getGraph: vi.fn().mockResolvedValue({ nodes: [{ id: 'x', node_type: 'Feature', label: 'X', metadata: null }], edges: [] }),
    });
    render(<App client={client} />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/algo deu errado/i);
    expect(tab(/busca/i)).toBeInTheDocument();
  });
});
