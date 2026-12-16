import { useState, type FormEvent } from 'react';
import { api, type ApiClient } from '../api/client';
import type { SearchResponse } from '../api/types';

type State =
  | { status: 'idle' }
  | { status: 'loading' }
  | { status: 'error'; message: string }
  | { status: 'done'; data: SearchResponse };

export function SearchView({ client = api }: { client?: ApiClient }) {
  const [q, setQ] = useState('');
  const [state, setState] = useState<State>({ status: 'idle' });

  async function submit(e: FormEvent) {
    e.preventDefault();
    const query = q.trim();
    if (!query) return;
    setState({ status: 'loading' });
    try {
      setState({ status: 'done', data: await client.search(query, new AbortController().signal) });
    } catch (err) {
      setState({ status: 'error', message: err instanceof Error ? err.message : String(err) });
    }
  }

  return (
    <section aria-labelledby="search-title">
      <h2 id="search-title">Busca semântica</h2>
      <form role="search" onSubmit={submit} className="search-form">
        <label htmlFor="q">Pergunta</label>
        <input id="q" type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Qual a regra de multa contratual para cliente Enterprise?" />
        <button type="submit">Buscar</button>
      </form>
      <div aria-live="polite">
        {state.status === 'idle' && <p className="state">Digite uma pergunta para consultar as regras de negócio.</p>}
        {state.status === 'loading' && (
          <p role="status" className="state">
            <span className="spinner" aria-hidden="true" /> Buscando…
          </p>
        )}
        {state.status === 'error' && (
          <p role="alert" className="state state-error">
            Falha na busca: {state.message}
          </p>
        )}
        {state.status === 'done' &&
          (state.data.results.length === 0 ? (
            <p className="state">Nenhum resultado para “{state.data.query}”.</p>
          ) : (
            <ol className="results">
              {state.data.results.map((r) => (
                <li key={r.id}>
                  <h3>{r.title}</h3>
                  <p>{r.snippet}</p>
                  <p className="scores">
                    <span>Score {r.score.toFixed(2)}</span> <span>BM25 {r.bm25.toFixed(2)}</span> <span>Vetor {r.vector.toFixed(2)}</span>
                  </p>
                  <code className="citation">{`[${r.citation.file} | ${r.citation.rule} | ${r.citation.version}]`}</code>
                </li>
              ))}
            </ol>
          ))}
      </div>
    </section>
  );
}
