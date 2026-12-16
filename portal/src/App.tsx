import { useEffect, useState } from 'react';
import { api, type ApiClient } from './api/client';
import { ContractsView } from './components/ContractsView';
import { GraphView } from './components/GraphView';
import { SearchView } from './components/SearchView';

const TABS = [
  { id: 'graph', label: 'Grafo' },
  { id: 'search', label: 'Busca' },
  { id: 'contracts', label: 'Contratos' },
] as const;
type TabId = (typeof TABS)[number]['id'];

type Theme = 'light' | 'dark';
const initialTheme = (): Theme =>
  (localStorage.getItem('theme') as Theme | null) ?? (matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light');

export function App({ client = api }: { client?: ApiClient }) {
  const [tab, setTab] = useState<TabId>('graph');
  const [theme, setTheme] = useState<Theme>(initialTheme);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
  }, [theme]);

  const toggleTheme = () => {
    const next = theme === 'dark' ? 'light' : 'dark';
    localStorage.setItem('theme', next);
    setTheme(next);
  };

  return (
    <>
      <a href="#main" className="skip">
        Ir para o conteúdo
      </a>
      <header className="topbar">
        <h1>
          <span className="logo" aria-hidden="true" />
          Project Brain
        </h1>
        <div role="tablist" aria-label="Seções" className="tabs">
          {TABS.map((t) => (
            <button
              key={t.id}
              role="tab"
              id={`tab-${t.id}`}
              aria-selected={tab === t.id}
              aria-controls="main"
              tabIndex={tab === t.id ? 0 : -1}
              onClick={() => setTab(t.id)}
              onKeyDown={(e) => {
                const i = TABS.findIndex((x) => x.id === tab);
                const d = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
                if (d) {
                  const next = TABS[(i + d + TABS.length) % TABS.length]!;
                  setTab(next.id);
                  document.getElementById(`tab-${next.id}`)?.focus();
                }
              }}
            >
              {t.label}
            </button>
          ))}
        </div>
        <button type="button" className="theme" onClick={toggleTheme} aria-label={`Alternar tema (atual: ${theme === 'dark' ? 'escuro' : 'claro'})`}>
          {theme === 'dark' ? '☀' : '☾'}
        </button>
      </header>
      <main id="main" role="tabpanel" aria-labelledby={`tab-${tab}`}>
        {tab === 'graph' && <GraphView client={client} />}
        {tab === 'search' && <SearchView client={client} />}
        {tab === 'contracts' && <ContractsView client={client} />}
      </main>
    </>
  );
}
