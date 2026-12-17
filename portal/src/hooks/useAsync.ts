import { useCallback, useEffect, useState } from 'react';

export type AsyncState<T> =
  | { status: 'loading' }
  | { status: 'error'; error: Error }
  | { status: 'success'; data: T };

/** Executa `fn` ao montar e quando `deps` mudam; `reload` repete a chamada. */
export function useAsync<T>(fn: (signal: AbortSignal) => Promise<T>, deps: unknown[]) {
  const [state, setState] = useState<AsyncState<T>>({ status: 'loading' });
  const [tick, setTick] = useState(0);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const run = useCallback(fn, deps);

  useEffect(() => {
    const ctrl = new AbortController();
    setState({ status: 'loading' });
    run(ctrl.signal).then(
      (data) => !ctrl.signal.aborted && setState({ status: 'success', data }),
      (e: unknown) => !ctrl.signal.aborted && setState({ status: 'error', error: e instanceof Error ? e : new Error(String(e)) }),
    );
    return () => ctrl.abort();
  }, [run, tick]);

  return { state, reload: () => setTick((t) => t + 1) };
}
