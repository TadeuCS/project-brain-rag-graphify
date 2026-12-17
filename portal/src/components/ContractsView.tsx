import { useState } from 'react';
import { api, type ApiClient } from '../api/client';
import { CONTRACT_STATUSES, isContractStatus, type ContractStatus } from '../api/types';
import { useAsync } from '../hooks/useAsync';
import { StateView } from './StateView';

const dateFmt = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short', timeZone: 'UTC' });
const fmt = (iso: string) => {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? '—' : dateFmt.format(d);
};

export function ContractsView({ client = api }: { client?: ApiClient }) {
  const { state, reload } = useAsync((s) => client.getContracts(s), [client]);
  const [filter, setFilter] = useState<ContractStatus | ''>('');

  return (
    <section aria-labelledby="contracts-title">
      <h2 id="contracts-title">Contratos</h2>
      <div className="filters">
        <label htmlFor="status">Status</label>
        <select id="status" value={filter} onChange={(e) => setFilter(isContractStatus(e.target.value) ? e.target.value : '')}>
          <option value="">Todos</option>
          {CONTRACT_STATUSES.map((s) => (
            <option key={s}>{s}</option>
          ))}
        </select>
      </div>
      <StateView state={state} onRetry={reload} emptyMessage="">
        {({ items: all, totalElements }) => {
          const rows = filter ? all.filter((c) => c.status === filter) : all;
          const notice = totalElements > all.length && (
            <p className="state">
              Mostrando {all.length} de {totalElements} contratos (os mais recentes).
            </p>
          );
          if (rows.length === 0) return (
            <>
              {notice}
              <p className="state">Nenhum contrato encontrado.</p>
            </>
          );
          return (
            <>
            {notice}
            <div className="table-wrap">
              <table>
                <caption className="sr-only">Contratos e seus status</caption>
                <thead>
                  <tr>
                    <th scope="col">Contrato</th>
                    <th scope="col">Perfil</th>
                    <th scope="col">Status</th>
                    <th scope="col">Envelope</th>
                    <th scope="col">Atualizado (UTC)</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((c) => (
                    <tr key={c.contractNumber}>
                      <td>{c.contractNumber}</td>
                      <td>{c.customerTier}</td>
                      <td>
                        <span className="badge" data-status={c.status}>
                          {c.status}
                        </span>
                      </td>
                      <td>{c.externalEnvelopeId ?? '—'}</td>
                      <td>{fmt(c.updatedAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            </>
          );
        }}
      </StateView>
    </section>
  );
}
