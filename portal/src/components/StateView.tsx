import type { ReactNode } from 'react';
import type { AsyncState } from '../hooks/useAsync';

interface Props<T> {
  state: AsyncState<T>;
  onRetry: () => void;
  isEmpty?: (data: T) => boolean;
  emptyMessage: string;
  children: (data: T) => ReactNode;
}

export function StateView<T>({ state, onRetry, isEmpty, emptyMessage, children }: Props<T>) {
  if (state.status === 'loading')
    return (
      <p role="status" className="state">
        <span className="spinner" aria-hidden="true" /> Carregando…
      </p>
    );
  if (state.status === 'error')
    return (
      <div role="alert" className="state state-error">
        <p>Não foi possível carregar os dados: {state.error.message}</p>
        <button type="button" onClick={onRetry}>
          Tentar novamente
        </button>
      </div>
    );
  if (isEmpty?.(state.data)) return <p className="state">{emptyMessage}</p>;
  return <>{children(state.data)}</>;
}
