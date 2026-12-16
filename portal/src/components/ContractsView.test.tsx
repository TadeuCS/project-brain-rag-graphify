import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ContractsView } from './ContractsView';
import { fakeClient } from '../test/fixtures';

describe('tabela de contratos', () => {
  it('lista contratos com badge de status', async () => {
    render(<ContractsView client={fakeClient()} />);
    const row = (await screen.findByText('CT-001')).closest('tr')!;
    expect(within(row).getByText('SIGNED')).toHaveAttribute('data-status', 'SIGNED');
    expect(screen.getAllByRole('row')).toHaveLength(4);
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
});
