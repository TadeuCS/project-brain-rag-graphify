import { useEffect, useState } from 'react';
import { api, type ApiClient } from './api/client';
import { ContractsView } from './components/ContractsView';
import { ErrorBoundary } from './components/ErrorBoundary';
import { GraphView } from './components/GraphView';
import { SearchView } from './components/SearchView';

const TABS = [
  { id: 'graph', label: 'Grafo' },
  { id: 'search', label: 'Busca' },
  { id: 'contracts', label: 'Contratos' },
] as const;
type TabId = (typeof TABS)[number]['id'];

type Theme = 'light' | 'dark';
const isTheme = (v: unknown): v is Theme => v === 'light' || v === 'dark';

function initialTheme(): Theme {
  try {
    const stored = localStorage.getItem('theme');
    if (isTheme(stored)) return stored;
  } catch {
    /* armazenamento bloqueado: usa a preferencia do sistema */
  }
  const dark = typeof window.matchMedia === 'function' && window.matchMedia('(prefers-color-scheme: dark)').matches;
  return dark ? 'dark' : 'light';
}

export function App({ client = api }: { client?: ApiClient }) {
  const [tab, setTab] = useState<TabId>('graph');
  const [theme, setTheme] = useState<Theme>(initialTheme);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
  }, [theme]);

  const toggleTheme = () => {
    const next = theme === 'dark' ? 'light' : 'dark';
    try {
      localStorage.setItem('theme', next);
    } catch {
      /* sem persistencia, o tema vale so na sessao */
    }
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
              aria-controls={`panel-${t.id}`}
              tabIndex={tab === t.id ? 0 : -1}
              onClick={() => setTab(t.id)}
              onKeyDown={(e) => {
                const i = TABS.findIndex((x) => x.id === tab);
                const target =
                  e.key === 'ArrowRight' ? i + 1 : e.key === 'ArrowLeft' ? i - 1 : e.key === 'Home' ? 0 : e.key === 'End' ? TABS.length - 1 : null;
                if (target === null) return;
                e.preventDefault();
                const next = TABS[(target + TABS.length) % TABS.length]!;
                setTab(next.id);
                document.getElementById(`tab-${next.id}`)?.focus();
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
      <main id="main">
        {TABS.map((t) => (
          <div key={t.id} role="tabpanel" id={`panel-${t.id}`} aria-labelledby={`tab-${t.id}`} hidden={tab !== t.id}>
            {tab === t.id && (
              <ErrorBoundary>
                {t.id === 'graph' && <GraphView client={client} />}
                {t.id === 'search' && <SearchView client={client} />}
                {t.id === 'contracts' && <ContractsView client={client} />}
              </ErrorBoundary>
            )}
          </div>
        ))}
      </main>
    </>
  );
}
