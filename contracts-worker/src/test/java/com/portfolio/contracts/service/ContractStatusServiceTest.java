package com.portfolio.contracts.service;

import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.notification.EvolutionApiClient;
import com.portfolio.contracts.repository.ContractRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.function.Supplier;

import static com.portfolio.contracts.TestFixtures.CLOCK;
import static com.portfolio.contracts.TestFixtures.event;
import static com.portfolio.contracts.TestFixtures.record;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Serviço de status do contrato")
class ContractStatusServiceTest {

    private ContractRecordRepository repo;
    private EvolutionApiClient whatsapp;
    private ContractStatusService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        repo = mock(ContractRecordRepository.class);
        whatsapp = mock(EvolutionApiClient.class);
        var lock = mock(ContractLock.class);
        when(lock.withLock(anyString(), any(Supplier.class))).thenAnswer(i -> ((Supplier<?>) i.getArgument(1)).get());
        service = new ContractStatusService(repo, lock, whatsapp, CLOCK);
    }

    @Test
    @DisplayName("SENT -> SIGNED persiste e notifica por WhatsApp")
    void shouldApplyAndNotify() {
        var rec = record(ContractStatus.SENT);
        when(repo.findById(event().contractId())).thenReturn(Optional.of(rec));

        boolean changed = service.apply(event().contractId(), ContractStatus.SIGNED);

        assertThat(changed).isTrue();
        assertThat(rec.getStatus()).isEqualTo(ContractStatus.SIGNED);
        verify(repo).save(rec);
        verify(whatsapp).sendText(any(), any());
    }

    @Test
    @DisplayName("status repetido é idempotente: não salva nem notifica")
    void shouldBeIdempotentForSameStatus() {
        var rec = record(ContractStatus.SIGNED);
        when(repo.findById(event().contractId())).thenReturn(Optional.of(rec));

        assertThat(service.apply(event().contractId(), ContractStatus.SIGNED)).isFalse();

        verify(repo, never()).save(any());
        verify(whatsapp, never()).sendText(any(), any());
    }

    @Test
    @DisplayName("transição inválida é ignorada sem erro")
    void shouldIgnoreInvalidTransition() {
        var rec = record(ContractStatus.EXPIRED);
        when(repo.findById(event().contractId())).thenReturn(Optional.of(rec));

        assertThat(service.apply(event().contractId(), ContractStatus.SIGNED)).isFalse();
        assertThat(rec.getStatus()).isEqualTo(ContractStatus.EXPIRED);
    }

    @Test
    @DisplayName("contrato inexistente retorna false")
    void shouldReturnFalseWhenMissing() {
        when(repo.findById(event().contractId())).thenReturn(Optional.empty());
        assertThat(service.apply(event().contractId(), ContractStatus.SIGNED)).isFalse();
    }

    @Test
    @DisplayName("falha na notificação não desfaz a mudança de status")
    void shouldKeepStatusWhenNotificationFails() {
        var rec = record(ContractStatus.SENT);
        when(repo.findById(event().contractId())).thenReturn(Optional.of(rec));
        doThrow(new IllegalStateException("evolution down")).when(whatsapp).sendText(any(), any());

        assertThat(service.apply(event().contractId(), ContractStatus.SIGNED)).isTrue();
        assertThat(rec.getStatus()).isEqualTo(ContractStatus.SIGNED);
    }

    @Test
    @DisplayName("sem telefone não notifica")
    void shouldSkipNotificationWithoutPhone() {
        var rec = new ContractRecord(event().contractId(), "CT-001", "ENTERPRISE", "D4SIGN", "env-1", null, null,
                ContractStatus.SENT, com.portfolio.contracts.TestFixtures.NOW, com.portfolio.contracts.TestFixtures.NOW,
                com.portfolio.contracts.TestFixtures.NOW);
        when(repo.findById(event().contractId())).thenReturn(Optional.of(rec));

        service.apply(event().contractId(), ContractStatus.EXPIRED);

        verify(whatsapp, never()).sendText(any(), any());
    }
}
