import type { Contract, GraphResponse, SearchResponse } from './types';

export class ApiError extends Error {
  readonly status: number;
  constructor(status: number, url: string) {
    super(`Falha ${status} ao chamar ${url}`);
    this.name = 'ApiError';
    this.status = status;
  }
}

export function createClient(baseUrl: string, fetchImpl: typeof fetch = (...a) => fetch(...a)) {
  async function get<T>(path: string, signal?: AbortSignal): Promise<T> {
    const url = `${baseUrl}${path}`;
    const res = await fetchImpl(url, { headers: { Accept: 'application/json' }, signal });
    if (!res.ok) throw new ApiError(res.status, url);
    return (await res.json()) as T;
  }
  return {
    search: (q: string, signal?: AbortSignal) => get<SearchResponse>(`/search?q=${encodeURIComponent(q)}`, signal),
    getGraph: (signal?: AbortSignal) => get<GraphResponse>('/graph', signal),
    getSubgraph: (node: string, depth = 1, signal?: AbortSignal) =>
      get<GraphResponse>(`/graph/subgraph?node=${encodeURIComponent(node)}&depth=${depth}`, signal),
    getContracts: (signal?: AbortSignal) => get<Contract[]>('/contracts', signal),
  };
}

export type ApiClient = ReturnType<typeof createClient>;

export const api: ApiClient = createClient(import.meta.env.VITE_API_BASE_URL ?? '/api');
