import { ApiError, createClient } from './client';

const json = (body: unknown, status = 200) =>
  Promise.resolve(new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } }));

describe('cliente da API', () => {
  it('busca com a query codificada na URL', async () => {
    const fetchMock = vi.fn(() => json({ query: 'multa & juros', results: [] }));
    const client = createClient('/api', fetchMock as unknown as typeof fetch);

    const res = await client.search('multa & juros');

    expect(fetchMock).toHaveBeenCalledWith('/api/search?q=multa%20%26%20juros', expect.anything());
    expect(res.results).toEqual([]);
  });

  it('carrega o grafo completo', async () => {
    const fetchMock = vi.fn(() => json({ nodes: [], edges: [] }));
    const client = createClient('/api', fetchMock as unknown as typeof fetch);

    await client.getGraph();

    expect(fetchMock).toHaveBeenCalledWith('/api/graph', expect.anything());
  });

  it('carrega o subgrafo com no e profundidade', async () => {
    const fetchMock = vi.fn(() => json({ nodes: [], edges: [] }));
    const client = createClient('/api', fetchMock as unknown as typeof fetch);

    await client.getSubgraph('feature:contract', 2);

    expect(fetchMock).toHaveBeenCalledWith('/api/graph/subgraph?node=feature%3Acontract&depth=2', expect.anything());
  });

  it('carrega contratos', async () => {
    const fetchMock = vi.fn(() => json([]));
    const client = createClient('/api', fetchMock as unknown as typeof fetch);

    expect(await client.getContracts()).toEqual([]);
  });

  it('lanca ApiError com o status quando a resposta nao e ok', async () => {
    const client = createClient('/api', (() => json({ error: 'x' }, 503)) as unknown as typeof fetch);

    await expect(client.getGraph()).rejects.toMatchObject({ name: 'ApiError', status: 503 });
    await expect(client.getGraph()).rejects.toBeInstanceOf(ApiError);
  });

  it('propaga falha de rede', async () => {
    const client = createClient('/api', (() => Promise.reject(new TypeError('offline'))) as unknown as typeof fetch);

    await expect(client.getContracts()).rejects.toThrow('offline');
  });
});
