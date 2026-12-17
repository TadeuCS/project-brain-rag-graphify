import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ContractsView } from './ContractsView';
import { contractPage, fakeClient } from '../test/fixtures';

describe('tabela de contratos', () => {
  it('lista contratos com badge de status', async () => {
    render(<ContractsView client={fakeClient()} />);
    const row = (await screen.findByText('CT-001')).closest('tr')!;
    expect(within(row).getByText('SIGNED')).toHaveAttribute('data-status', 'SIGNED');
    expect(screen.getAllByRole('row')).toHaveLength(4);
  });

  it('avisa quando ha mais contratos do que a pagina carregada', async () => {
    const page = { ...contractPage, totalElements: 250 };
    render(<ContractsView client={fakeClient({ getContracts: vi.fn().mockResolvedValue(page) })} />);
    expect(await screen.findByText(/mostrando 3 de 250/i)).toBeInTheDocument();
  });

  it('avisa o limite da pagina mesmo quando o filtro nao encontra contratos', async () => {
    const page = { ...contractPage, totalElements: 250 };
    render(<ContractsView client={fakeClient({ getContracts: vi.fn().mockResolvedValue(page) })} />);
    await screen.findByText('CT-001');
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /status/i }), 'EXPIRED');
    expect(screen.getByText(/nenhum contrato/i)).toBeInTheDocument();
    expect(screen.getByText(/mostrando 3 de 250/i)).toBeInTheDocument();
  });

  it('filtra por status', async () => {
    render(<ContractsView client={fakeClient()} />);
    await screen.findByText('CT-001');
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /status/i }), 'PENDING');
    expect(screen.getByText('CT-002')).toBeInTheDocument();
    expect(screen.queryByText('CT-001')).not.toBeInTheDocument();
  });

  it('mostra vazio quando o filtro nao encontra contratos', async () => {
    render(<ContractsView client={fakeClient()} />);
    await screen.findByText('CT-001');
    await userEvent.selectOptions(screen.getByRole('combobox', { name: /status/i }), 'EXPIRED');
    expect(screen.getByText(/nenhum contrato/i)).toBeInTheDocument();
  });

  it('mostra erro de carregamento', async () => {
    render(<ContractsView client={fakeClient({ getContracts: vi.fn().mockRejectedValue(new Error('500')) })} />);
    expect(await screen.findByRole('alert')).toHaveTextContent('500');
  });

  it('mostra traco quando a data de atualizacao e invalida', async () => {
    const bad = { contractNumber: 'CT-9', customerTier: 'X', status: 'SENT' as const, externalEnvelopeId: null, updatedAt: 'ontem' };
    render(<ContractsView client={fakeClient({ getContracts: vi.fn().mockResolvedValue({ items: [bad], page: 0, size: 100, totalElements: 1 }) })} />);
    const row = (await screen.findByText('CT-9')).closest('tr')!;
    const cells = within(row).getAllByRole('cell');
    expect(cells[4]).toHaveTextContent('—');
    expect(cells[3]).toHaveTextContent('—');
  });

  it('mantem todos os contratos quando o valor do select e desconhecido', async () => {
    render(<ContractsView client={fakeClient()} />);
    await screen.findByText('CT-001');
    const select = screen.getByRole('combobox', { name: /status/i });
    fireEvent.change(select, { target: { value: 'HACK' } });
    expect(screen.getAllByRole('row')).toHaveLength(4);
  });
});
