import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { SearchView } from './SearchView';
import { fakeClient, search } from '../test/fixtures';

describe('busca semantica', () => {
  it('orienta o usuario antes da primeira busca', () => {
    render(<SearchView client={fakeClient()} />);
    expect(screen.getByText(/digite uma pergunta/i)).toBeInTheDocument();
  });

  it('mostra resultados com scores e citacao', async () => {
    const client = fakeClient();
    render(<SearchView client={client} />);
    await userEvent.type(screen.getByRole('searchbox', { name: /pergunta/i }), 'multa{Enter}');
    expect(await screen.findByText('[domain/features/contracts/rules.yaml | penalty | v3]')).toBeInTheDocument();
    expect(client.search).toHaveBeenCalledWith('multa', expect.anything());
    expect(screen.getByText(/BM25 4\.20/)).toBeInTheDocument();
    expect(screen.getByText(/vetor 0\.71/i)).toBeInTheDocument();
  });

  it('nao busca com texto vazio', async () => {
    const client = fakeClient();
    render(<SearchView client={client} />);
    await userEvent.click(screen.getByRole('button', { name: /buscar/i }));
    expect(client.search).not.toHaveBeenCalled();
  });

  it('mostra estado vazio sem resultados', async () => {
    const client = fakeClient({ search: vi.fn().mockResolvedValue({ ...search, results: [] }) });
    render(<SearchView client={client} />);
    await userEvent.type(screen.getByRole('searchbox'), 'xyz{Enter}');
    expect(await screen.findByText(/nenhum resultado/i)).toBeInTheDocument();
  });

  it('mostra erro quando a busca falha', async () => {
    const client = fakeClient({ search: vi.fn().mockRejectedValue(new Error('fora do ar')) });
    render(<SearchView client={client} />);
    await userEvent.type(screen.getByRole('searchbox'), 'multa{Enter}');
    expect(await screen.findByRole('alert')).toHaveTextContent(/fora do ar/);
  });
});
