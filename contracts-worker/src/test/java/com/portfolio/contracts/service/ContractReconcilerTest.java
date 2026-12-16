package com.portfolio.contracts.service;

import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.provider.ProviderRejectedException;
import com.portfolio.contracts.provider.ProviderUnavailableException;
import com.portfolio.contracts.provider.SignatureProviderClient;
import com.portfolio.contracts.repository.ContractRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.portfolio.contracts.TestFixtures.CLOCK;
import static com.portfolio.contracts.TestFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Reconciliador de contratos")
class ContractReconcilerTest {

    private ContractRecordRepository repo;
    private SignatureProviderClient provider;
    private ContractStatusService statusService;
    private ContractReconciler reconciler;

    @BeforeEach
    void setUp() {
        repo = mock(ContractRecordRepository.class);
        provider = mock(SignatureProviderClient.class);
        statusService = mock(ContractStatusService.class);
        var retry = new RetryExecutor(2, Duration.ofMillis(1), 1, d -> { });
        reconciler = new ContractReconciler(repo, provider, retry, statusService, CLOCK);
    }

    private ContractRecord rec(ContractStatus status, boolean expired) {
        return new ContractRecord(UUID.randomUUID(), "CT-" + UUID.randomUUID(), "ENTERPRISE", "D4SIGN",
                status == ContractStatus.SENT ? "env-1" : null, null, "55", status, NOW, NOW,
                expired ? NOW.minusSeconds(60) : NOW.plusSeconds(60));
    }

    @Test
    @DisplayName("SENT sem webhook mas assinado no provedor vira SIGNED")
    void shouldCorrectStatusFromProvider() {
        var r = rec(ContractStatus.SENT, false);
        when(repo.findByStatusIn(any())).thenReturn(List.of(r));
        when(provider.getEnvelopeStatus("D4SIGN", "env-1")).thenReturn("SIGNED");
        when(statusService.apply(r.getId(), ContractStatus.SIGNED)).thenReturn(true);

        assertThat(reconciler.reconcileAll()).isEqualTo(1);
        verify(statusService).apply(r.getId(), ContractStatus.SIGNED);
    }

    @Test
    @DisplayName("SENT vencido e ainda SENT no provedor expira")
    void shouldExpireWhenOverdue() {
        var r = rec(ContractStatus.SENT, true);
        when(repo.findByStatusIn(any())).thenReturn(List.of(r));
        when(provider.getEnvelopeStatus("D4SIGN", "env-1")).thenReturn("SENT");
        when(statusService.apply(r.getId(), ContractStatus.EXPIRED)).thenReturn(true);

        assertThat(reconciler.reconcileAll()).isEqualTo(1);
    }

    @Test
    @DisplayName("PENDING vencido expira sem consultar o provedor")
    void shouldExpirePendingWithoutProviderCall() {
        var r = rec(ContractStatus.PENDING, true);
        when(repo.findByStatusIn(any())).thenReturn(List.of(r));
        when(statusService.apply(r.getId(), ContractStatus.EXPIRED)).thenReturn(true);

        reconciler.reconcileAll();

        verify(provider, never()).getEnvelopeStatus(any(), any());
    }

    @Test
    @DisplayName("SENT dentro do prazo e sem mudança não é alterado")
    void shouldLeaveUntouchedWhenNothingChanged() {
        var r = rec(ContractStatus.SENT, false);
        when(repo.findByStatusIn(any())).thenReturn(List.of(r));
        when(provider.getEnvelopeStatus("D4SIGN", "env-1")).thenReturn("SENT");

        assertThat(reconciler.reconcileAll()).isZero();
        verify(statusService, never()).apply(any(), any());
    }

    @Test
    @DisplayName("erro do provedor em um contrato não interrompe os demais")
    void shouldContinueAfterProviderFailure() {
        var bad = rec(ContractStatus.SENT, false);
        var good = rec(ContractStatus.SENT, false);
        when(repo.findByStatusIn(any())).thenReturn(List.of(bad, good));
        when(provider.getEnvelopeStatus(any(), any()))
                .thenThrow(new ProviderUnavailableException("503", null))
                .thenThrow(new ProviderUnavailableException("503", null))
                .thenReturn("SIGNED");
        when(statusService.apply(good.getId(), ContractStatus.SIGNED)).thenReturn(true);

        assertThat(reconciler.reconcileAll()).isEqualTo(1);
    }

    @Test
    @DisplayName("status desconhecido do provedor é ignorado")
    void shouldIgnoreUnknownProviderStatus() {
        var r = rec(ContractStatus.SENT, false);
        when(repo.findByStatusIn(any())).thenReturn(List.of(r));
        when(provider.getEnvelopeStatus(any(), any())).thenReturn("WAT");

        assertThat(reconciler.reconcileAll()).isZero();
    }

    @Test
    @DisplayName("reconcile agendado delega para reconcileAll")
    void shouldRunScheduledEntryPoint() {
        when(repo.findByStatusIn(any())).thenReturn(List.of());
        reconciler.reconcile();
        verify(repo).findByStatusIn(any());
    }

    @Test
    @DisplayName("provedor rejeita a consulta (4xx) e o contrato vencido ainda expira")
    void shouldExpireOverdueWhenProviderRejectsStatusQuery() {
        var r = rec(ContractStatus.SENT, true);
        when(repo.findByStatusIn(any())).thenReturn(List.of(r));
        when(provider.getEnvelopeStatus(any(), any())).thenThrow(new ProviderRejectedException("404"));
        when(statusService.apply(r.getId(), ContractStatus.EXPIRED)).thenReturn(true);

        assertThat(reconciler.reconcileAll()).isEqualTo(1);
    }

    @Test
    @DisplayName("provedor indisponível (5xx) mantém o fail-safe e não expira o contrato vencido")
    void shouldNotExpireOverdueWhenProviderUnavailable() {
        var r = rec(ContractStatus.SENT, true);
        when(repo.findByStatusIn(any())).thenReturn(List.of(r));
        when(provider.getEnvelopeStatus(any(), any())).thenThrow(new ProviderUnavailableException("503", null));

        assertThat(reconciler.reconcileAll()).isZero();
        verify(statusService, never()).apply(any(), any());
    }
}
