import { ApiError, createClient } from './client';

const json = (body: unknown, status = 200) =>
  Promise.resolve(new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } }));
const make = (fetchMock: unknown, contractsBase?: string) =>
  createClient('/api', fetchMock as typeof fetch, contractsBase);

describe('cliente da API', () => {
  it('busca com a query codificada e top_k padrao 5', async () => {
    const fetchMock = vi.fn(() => json({ query: 'multa & juros', results: [] }));

    const res = await make(fetchMock).search('multa & juros');

    expect(fetchMock).toHaveBeenCalledWith('/api/search?q=multa%20%26%20juros&top_k=5', expect.anything());
    expect(res.results).toEqual([]);
  });

  it('busca com top_k informado', async () => {
    const fetchMock = vi.fn(() => json({ query: 'a', results: [] }));

    await make(fetchMock).search('a', undefined, 50);

    expect(fetchMock).toHaveBeenCalledWith('/api/search?q=a&top_k=50', expect.anything());
  });

  it.each([0, 51, 1.5])('rejeita top_k invalido (%s) sem chamar a rede', async (topK) => {
    const fetchMock = vi.fn();

    await expect(make(fetchMock).search('a', undefined, topK)).rejects.toThrow(RangeError);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('carrega o grafo completo', async () => {
    const fetchMock = vi.fn(() => json({ nodes: [], edges: [] }));

    await make(fetchMock).getGraph();

    expect(fetchMock).toHaveBeenCalledWith('/api/graph', expect.anything());
  });

  it('carrega o subgrafo com profundidade padrao 3', async () => {
    const fetchMock = vi.fn(() => json({ nodes: [], edges: [] }));

    await make(fetchMock).getSubgraph('feature:contract-signing');

    expect(fetchMock).toHaveBeenCalledWith('/api/graph/subgraph?node=feature%3Acontract-signing&depth=3', expect.anything());
  });

  it.each([0, 6, 2.5])('rejeita profundidade invalida (%s) sem chamar a rede', async (depth) => {
    const fetchMock = vi.fn();

    await expect(make(fetchMock).getSubgraph('x', depth)).rejects.toThrow(RangeError);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('carrega contratos da base propria do contracts-worker', async () => {
    const fetchMock = vi.fn(() => json({ items: [], page: 0, size: 100, totalElements: 0 }));

    expect(await make(fetchMock, '/cw').getContracts()).toEqual({ items: [], page: 0, size: 100, totalElements: 0 });
    expect(fetchMock).toHaveBeenCalledWith('/cw/contracts?page=0&size=100', expect.anything());
  });

  it('usa /contracts-api como base de contratos por padrao', async () => {
    const fetchMock = vi.fn(() => json({ items: [], page: 0, size: 100, totalElements: 0 }));

    await make(fetchMock).getContracts();

    expect(fetchMock).toHaveBeenCalledWith('/contracts-api/contracts?page=0&size=100', expect.anything());
  });

  it('expoe a mensagem {error} do engine no ApiError (400/404)', async () => {
    const client = make(() => json({ error: 'node nao encontrado' }, 404));

    await expect(client.getGraph()).rejects.toMatchObject({ name: 'ApiError', status: 404 });
    await expect(client.getGraph()).rejects.toThrow(/node nao encontrado/);
    await expect(client.getGraph()).rejects.toBeInstanceOf(ApiError);
  });

  it('usa mensagem generica quando o erro nao traz {error}', async () => {
    const client = make(() => Promise.resolve(new Response('<html>', { status: 503 })));

    await expect(client.getGraph()).rejects.toThrow(/503/);
  });

  it('traduz JSON invalido em erro amigavel', async () => {
    const client = make(() => Promise.resolve(new Response('<html>nao e json', { status: 200 })));

    await expect(client.getGraph()).rejects.toThrow(/resposta inv[aá]lida/i);
  });

  it('propaga falha de rede', async () => {
    const client = make(() => Promise.reject(new TypeError('offline')));

    await expect(client.getContracts()).rejects.toThrow('offline');
  });
});
