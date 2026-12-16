import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { App } from './App';
import { fakeClient } from './test/fixtures';

describe('portal', () => {
  it('navega entre as abas', async () => {
    render(<App client={fakeClient()} />);
    expect(screen.getByRole('tab', { name: /grafo/i })).toHaveAttribute('aria-selected', 'true');
    await userEvent.click(screen.getByRole('tab', { name: /contratos/i }));
    expect(await screen.findByText('CT-001')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: /busca/i }));
    expect(screen.getByRole('searchbox')).toBeInTheDocument();
  });

  it('alterna o tema claro e escuro e persiste a escolha', async () => {
    localStorage.clear();
    render(<App client={fakeClient()} />);
    await userEvent.click(screen.getByRole('button', { name: /tema/i }));
    const first = document.documentElement.dataset.theme;
    expect(['light', 'dark']).toContain(first);
    await userEvent.click(screen.getByRole('button', { name: /tema/i }));
    expect(document.documentElement.dataset.theme).not.toBe(first);
    expect(localStorage.getItem('theme')).toBe(document.documentElement.dataset.theme);
  });
});
