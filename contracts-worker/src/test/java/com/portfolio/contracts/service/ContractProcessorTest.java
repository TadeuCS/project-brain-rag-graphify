package com.portfolio.contracts.service;

import com.portfolio.contracts.domain.ContractEvent;
import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.domain.IdempotencyKeyRecord;
import com.portfolio.contracts.provider.ProviderUnavailableException;
import com.portfolio.contracts.provider.SignatureProviderClient;
import com.portfolio.contracts.repository.ContractRecordRepository;
import com.portfolio.contracts.storage.DocumentStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static com.portfolio.contracts.TestFixtures.CLOCK;
import static com.portfolio.contracts.TestFixtures.NOW;
import static com.portfolio.contracts.TestFixtures.event;
import static com.portfolio.contracts.TestFixtures.props;
import static com.portfolio.contracts.TestFixtures.record;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Processador de contratos")
class ContractProcessorTest {

    private IdempotencyService idempotency;
    private ContractLock lock;
    private ContractRecordRepository repo;
    private DocumentStorage storage;
    private SignatureProviderClient provider;
    private final List<Duration> sleeps = new ArrayList<>();
    private ContractProcessor processor;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        idempotency = mock(IdempotencyService.class);
        lock = mock(ContractLock.class);
        repo = mock(ContractRecordRepository.class);
        storage = mock(DocumentStorage.class);
        provider = mock(SignatureProviderClient.class);
        when(idempotency.claim(anyString(), any())).thenReturn(new IdempotencyService.Claim(false, Optional.empty()));
        when(lock.withLock(anyString(), any(Supplier.class))).thenAnswer(i -> ((Supplier<?>) i.getArgument(1)).get());
        when(repo.save(any(ContractRecord.class))).thenAnswer(i -> i.getArgument(0));
        when(provider.createEnvelope(any())).thenReturn("env-77");
        var retry = new RetryExecutor(3, Duration.ofMillis(10), 2.0, sleeps::add);
        processor = new ContractProcessor(idempotency, lock, repo, storage, provider, retry, props(), CLOCK);
    }

    @Test
    @DisplayName("fluxo feliz: cria registro, envia PDF ao S3, cria envelope e marca SENT")
    void shouldProcessNewContract() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.empty());

        var outcome = processor.process(event());

        assertThat(outcome.status()).isEqualTo(ContractStatus.SENT);
        assertThat(outcome.duplicate()).isFalse();
        var captor = ArgumentCaptor.forClass(byte[].class);
        verify(storage).put(eq("contracts/CT-001.pdf"), captor.capture());
        assertThat(new String(captor.getValue(), 0, 5)).isEqualTo("%PDF-");
        var saved = ArgumentCaptor.forClass(ContractRecord.class);
        verify(repo, times(2)).save(saved.capture());
        var last = saved.getAllValues().get(1);
        assertThat(last.getExternalEnvelopeId()).isEqualTo("env-77");
        assertThat(last.getStatus()).isEqualTo(ContractStatus.SENT);
        assertThat(last.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        verify(idempotency).complete("idem-1");
    }

    @Test
    @DisplayName("usa o PDF do evento quando presente")
    void shouldUseEventPdfWhenPresent() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.empty());
        var ev = new ContractEvent("idem-1", event().contractId(), "CT-001", "ENTERPRISE", "D4SIGN", "55", new byte[]{1, 2});

        processor.process(ev);

        verify(storage).put("contracts/CT-001.pdf", new byte[]{1, 2});
    }

    @Test
    @DisplayName("evento duplicado já concluído não reprocessa e devolve o status anterior")
    void shouldReturnPreviousResultForDuplicate() {
        var previous = new IdempotencyKeyRecord("idem-1", event().contractId(), IdempotencyService.COMPLETED, NOW);
        when(idempotency.claim(anyString(), any())).thenReturn(new IdempotencyService.Claim(true, Optional.of(previous)));
        when(repo.findById(event().contractId())).thenReturn(Optional.of(record(ContractStatus.SENT)));

        var outcome = processor.process(event());

        assertThat(outcome.duplicate()).isTrue();
        assertThat(outcome.status()).isEqualTo(ContractStatus.SENT);
        verify(storage, never()).put(any(), any());
        verify(provider, never()).createEnvelope(any());
    }

    @Test
    @DisplayName("duplicata em processamento lança ContractInProgressException")
    void shouldFailWhenDuplicateStillProcessing() {
        var previous = new IdempotencyKeyRecord("idem-1", event().contractId(), "PROCESSING", NOW);
        when(idempotency.claim(anyString(), any())).thenReturn(new IdempotencyService.Claim(true, Optional.of(previous)));

        assertThatThrownBy(() -> processor.process(event())).isInstanceOf(ContractInProgressException.class);
        verify(provider, never()).createEnvelope(any());
    }

    @Test
    @DisplayName("duplicata sem registro anterior também é tratada como em andamento")
    void shouldFailWhenDuplicateHasNoRecord() {
        when(idempotency.claim(anyString(), any())).thenReturn(new IdempotencyService.Claim(true, Optional.empty()));

        assertThatThrownBy(() -> processor.process(event())).isInstanceOf(ContractInProgressException.class);
    }

    @Test
    @DisplayName("contrato que não está PENDING não é reenviado")
    void shouldSkipWhenNotPending() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(record(ContractStatus.SENT)));

        var outcome = processor.process(event());

        assertThat(outcome.status()).isEqualTo(ContractStatus.SENT);
        verify(provider, never()).createEnvelope(any());
    }

    @Test
    @DisplayName("provedor 5xx: tenta com backoff exponencial e concluindo com sucesso")
    void shouldRetryProviderWithBackoff() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(record(ContractStatus.PENDING)));
        when(provider.createEnvelope(any()))
                .thenThrow(new ProviderUnavailableException("503", null))
                .thenThrow(new ProviderUnavailableException("503", null))
                .thenReturn("env-ok");

        var outcome = processor.process(event());

        assertThat(outcome.status()).isEqualTo(ContractStatus.SENT);
        assertThat(sleeps).containsExactly(Duration.ofMillis(10), Duration.ofMillis(20));
    }

    @Test
    @DisplayName("provedor 5xx persistente: propaga erro, libera idempotência e mantém PENDING")
    void shouldPropagateAfterRetriesExhausted() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(record(ContractStatus.PENDING)));
        when(provider.createEnvelope(any())).thenThrow(new ProviderUnavailableException("503", null));

        assertThatThrownBy(() -> processor.process(event())).isInstanceOf(ProviderUnavailableException.class);

        verify(provider, times(3)).createEnvelope(any());
        verify(idempotency).release("idem-1");
        verify(idempotency, never()).complete(any());
    }

    @Test
    @DisplayName("S3 indisponível: não chama o provedor e libera a idempotência")
    void shouldNotCallProviderWhenS3Fails() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(record(ContractStatus.PENDING)));
        doThrow(new IllegalStateException("S3 down")).when(storage).put(any(), any());

        assertThatThrownBy(() -> processor.process(event())).hasMessage("S3 down");

        verify(provider, never()).createEnvelope(any());
        verify(idempotency).release("idem-1");
    }

    @Test
    @DisplayName("lock ocupado por outro worker propaga sem liberar a chave de idempotência")
    void shouldNotReleaseKeyWhenLockIsHeld() {
        when(lock.withLock(anyString(), any(Supplier.class))).thenThrow(new ContractLockedException("CT-001"));

        assertThatThrownBy(() -> processor.process(event())).isInstanceOf(ContractLockedException.class);
        verify(idempotency, never()).release(anyString());
    }

    @Test
    @DisplayName("handleExhausted marca o contrato PENDING como FAILED")
    void shouldMarkFailedWhenExhausted() {
        var rec = record(ContractStatus.PENDING);
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(rec));

        processor.handleExhausted(event());

        assertThat(rec.getStatus()).isEqualTo(ContractStatus.FAILED);
        verify(repo).save(rec);
    }

    @Test
    @DisplayName("handleExhausted ignora contrato inexistente ou já finalizado")
    void shouldIgnoreExhaustedWhenMissingOrFinal() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.empty());
        processor.handleExhausted(event());

        var signed = record(ContractStatus.SIGNED);
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(signed));
        processor.handleExhausted(event());

        assertThat(signed.getStatus()).isEqualTo(ContractStatus.SIGNED);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("falha no release não mascara o erro original e fica como suprimida")
    void shouldNotMaskOriginalErrorWhenReleaseFails() {
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(record(ContractStatus.PENDING)));
        doThrow(new IllegalStateException("S3 down")).when(storage).put(any(), any());
        doThrow(new IllegalStateException("redis down")).when(idempotency).release("idem-1");

        assertThatThrownBy(() -> processor.process(event()))
                .hasMessage("S3 down")
                .satisfies(e -> assertThat(e.getSuppressed()).hasSize(1)
                        .allSatisfy(s -> assertThat(s).hasMessage("redis down")));
    }

    @Test
    @DisplayName("contrato PENDING que já tem envelope no provedor não cria um segundo envelope")
    void shouldReuseExistingEnvelopeId() {
        var rec = new ContractRecord(event().contractId(), "CT-001", "ENTERPRISE", "D4SIGN", "env-old", null,
                "55", ContractStatus.PENDING, NOW, NOW, NOW.plusSeconds(60));
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(rec));

        var outcome = processor.process(event());

        assertThat(outcome.status()).isEqualTo(ContractStatus.SENT);
        assertThat(rec.getExternalEnvelopeId()).isEqualTo("env-old");
        verify(provider, never()).createEnvelope(any());
        verify(repo).save(rec);
    }

    @Test
    @DisplayName("falha do save após criar o envelope: reprocessar reenvia a mesma chave de deduplicação")
    void shouldReuseSameDedupKeyWhenSaveFailedAfterEnvelope() {
        // the failed save left PENDING in the database, so the retry reloads a fresh PENDING record
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(record(ContractStatus.PENDING)))
                .thenReturn(Optional.of(record(ContractStatus.PENDING)));
        when(repo.save(any(ContractRecord.class)))
                .thenThrow(new IllegalStateException("db down"))
                .thenAnswer(i -> i.getArgument(0));

        assertThatThrownBy(() -> processor.process(event())).hasMessage("db down");
        processor.process(event());

        var requests = ArgumentCaptor.forClass(SignatureProviderClient.EnvelopeRequest.class);
        verify(provider, times(2)).createEnvelope(requests.capture());
        assertThat(requests.getAllValues()).extracting(SignatureProviderClient.EnvelopeRequest::contractNumber)
                .containsOnly("CT-001");
    }

    @Test
    @DisplayName("handleExhausted não marca FAILED um contrato SENT (fica para o reconciliador)")
    void shouldLeaveSentContractToReconcilerWhenExhausted() {
        var sent = record(ContractStatus.SENT);
        when(repo.findByContractNumber("CT-001")).thenReturn(Optional.of(sent));

        processor.handleExhausted(event());

        assertThat(sent.getStatus()).isEqualTo(ContractStatus.SENT);
        verify(repo, never()).save(any());
    }
}
