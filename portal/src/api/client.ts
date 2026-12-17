import type { ContractPage, GraphResponse, SearchResponse } from './types';

export class ApiError extends Error {
  readonly status: number;
  constructor(status: number, url: string, detail?: string) {
    super(detail ? `Falha ${status} ao chamar ${url}: ${detail}` : `Falha ${status} ao chamar ${url}`);
    this.name = 'ApiError';
    this.status = status;
  }
}

const inRange = (n: number, min: number, max: number) => Number.isInteger(n) && n >= min && n <= max;

/** Le `{error: string}` dos 400/404 do engine; ignora corpo que nao seja esse formato. */
async function errorDetail(res: Response): Promise<string | undefined> {
  try {
    const body: unknown = await res.json();
    if (typeof body === 'object' && body !== null && 'error' in body && typeof body.error === 'string') return body.error;
  } catch {
    /* corpo nao-JSON: segue com a mensagem generica */
  }
  return undefined;
}

/**
 * `baseUrl` aponta para o rag_graph_engine (/search, /graph, /graph/subgraph).
 * `contractsBaseUrl` e uma base SEPARADA para `GET /contracts` do contracts-worker (contracts-worker/openapi.yaml).
 */
export function createClient(
  baseUrl: string,
  fetchImpl: typeof fetch = (...a) => fetch(...a),
  contractsBaseUrl = '/contracts-api',
) {
  async function get<T>(base: string, path: string, signal?: AbortSignal): Promise<T> {
    const url = `${base}${path}`;
    const res = await fetchImpl(url, { headers: { Accept: 'application/json' }, signal });
    if (!res.ok) throw new ApiError(res.status, url, await errorDetail(res));
    try {
      return (await res.json()) as T;
    } catch {
      throw new Error(`Resposta inválida (não é JSON) de ${url}`);
    }
  }
  return {
    search: (q: string, signal?: AbortSignal, topK = 5) => {
      if (!inRange(topK, 1, 50)) return Promise.reject(new RangeError('top_k deve ser inteiro entre 1 e 50'));
      return get<SearchResponse>(baseUrl, `/search?q=${encodeURIComponent(q)}&top_k=${topK}`, signal);
    },
    getGraph: (signal?: AbortSignal) => get<GraphResponse>(baseUrl, '/graph', signal),
    getSubgraph: (node: string, depth = 3, signal?: AbortSignal) => {
      if (!inRange(depth, 1, 5)) return Promise.reject(new RangeError('depth deve ser inteiro entre 1 e 5'));
      return get<GraphResponse>(baseUrl, `/graph/subgraph?node=${encodeURIComponent(node)}&depth=${depth}`, signal);
    },
    getContracts: (signal?: AbortSignal) => get<ContractPage>(contractsBaseUrl, '/contracts?page=0&size=100', signal),
  };
}

export type ApiClient = ReturnType<typeof createClient>;

export const api: ApiClient = createClient(
  import.meta.env.VITE_API_BASE_URL ?? '/api',
  undefined,
  import.meta.env.VITE_CONTRACTS_API_URL ?? '/contracts-api',
);
