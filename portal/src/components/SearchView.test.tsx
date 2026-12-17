import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { SearchView } from './SearchView';
import { fakeClient, search } from '../test/fixtures';
import type { SearchResponse } from '../api/types';

const deferred = () => {
  let resolve!: (v: SearchResponse) => void;
  const promise = new Promise<SearchResponse>((r) => (resolve = r));
  return { promise, resolve };
};
const reply = (query: string): SearchResponse => ({ ...search, query, results: [{ ...search.results[0]!, title: `Titulo ${query}` }] });

describe('busca semantica', () => {
  it('orienta o usuario antes da primeira busca', () => {
    render(<SearchView client={fakeClient()} />);
    expect(screen.getByText(/digite uma pergunta/i)).toBeInTheDocument();
  });

  it('mostra resultados com scores e a citacao.text do engine', async () => {
    const client = fakeClient();
    render(<SearchView client={client} />);
    await userEvent.type(screen.getByRole('searchbox', { name: /pergunta/i }), 'multa{Enter}');
    expect(await screen.findByText('[domain/features/contract-signing/rules.yaml | rule=CS-PENALTY-ENTERPRISE | v1.2.0]')).toBeInTheDocument();
    expect(client.search).toHaveBeenCalledWith('multa', expect.any(AbortSignal));
    expect(screen.getByText(/BM25 0\.90/)).toBeInTheDocument();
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

  it('descarta a resposta antiga que chega depois da nova', async () => {
    const first = deferred();
    const second = deferred();
    const searchMock = vi.fn().mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise);
    render(<SearchView client={fakeClient({ search: searchMock })} />);
    const box = screen.getByRole('searchbox');

    await userEvent.type(box, 'antiga{Enter}');
    await userEvent.clear(box);
    await userEvent.type(box, 'nova{Enter}');
    await act(async () => second.resolve(reply('nova')));
    await act(async () => first.resolve(reply('antiga')));

    expect(screen.getByText('Titulo nova')).toBeInTheDocument();
    expect(screen.queryByText('Titulo antiga')).not.toBeInTheDocument();
    expect(searchMock.mock.calls[0]![1].aborted).toBe(true);
  });

  it('descarta erro tardio da busca abortada', async () => {
    let rejectFirst!: (e: Error) => void;
    const first = new Promise<SearchResponse>((_, rej) => (rejectFirst = rej));
    const searchMock = vi.fn().mockReturnValueOnce(first).mockResolvedValueOnce(reply('nova'));
    render(<SearchView client={fakeClient({ search: searchMock })} />);
    const box = screen.getByRole('searchbox');

    await userEvent.type(box, 'a{Enter}');
    await userEvent.type(box, 'b{Enter}');
    await act(async () => rejectFirst(new Error('abortada')));

    expect(await screen.findByText('Titulo nova')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('aborta a busca em andamento ao desmontar e nao atualiza o estado', async () => {
    const pending = deferred();
    const searchMock = vi.fn().mockReturnValue(pending.promise);
    const errors = vi.spyOn(console, 'error').mockImplementation(() => {});
    const { unmount } = render(<SearchView client={fakeClient({ search: searchMock })} />);

    await userEvent.type(screen.getByRole('searchbox'), 'x{Enter}');
    unmount();
    await act(async () => pending.resolve(reply('x')));

    expect(searchMock.mock.calls[0]![1].aborted).toBe(true);
    expect(errors).not.toHaveBeenCalled();
    errors.mockRestore();
  });
});
