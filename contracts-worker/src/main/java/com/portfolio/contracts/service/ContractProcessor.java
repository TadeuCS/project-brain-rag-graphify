package com.portfolio.contracts.service;

import com.portfolio.contracts.config.ContractsProperties;
import com.portfolio.contracts.domain.ContractEvent;
import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.pdf.SimplePdfGenerator;
import com.portfolio.contracts.provider.SignatureProviderClient;
import com.portfolio.contracts.repository.ContractRecordRepository;
import com.portfolio.contracts.storage.DocumentStorage;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Service
public class ContractProcessor {

    private final IdempotencyService idempotency;
    private final ContractLock lock;
    private final ContractRecordRepository repository;
    private final DocumentStorage storage;
    private final SignatureProviderClient provider;
    private final RetryExecutor retry;
    private final Duration signatureTtl;
    private final Clock clock;

    public ContractProcessor(IdempotencyService idempotency, ContractLock lock, ContractRecordRepository repository,
                             DocumentStorage storage, SignatureProviderClient provider, RetryExecutor retry,
                             ContractsProperties props, Clock clock) {
        this.idempotency = idempotency;
        this.lock = lock;
        this.repository = repository;
        this.storage = storage;
        this.provider = provider;
        this.retry = retry;
        this.signatureTtl = Duration.ofDays(props.signatureTtlDays());
        this.clock = clock;
    }

    public ProcessingOutcome process(ContractEvent event) {
        var claim = idempotency.claim(event.idempotencyKey(), event.contractId());
        if (claim.duplicate()) {
            return previousResult(event, claim);
        }
        try {
            var outcome = lock.withLock(event.contractNumber(), () -> send(event));
            idempotency.complete(event.idempotencyKey());
            return outcome;
        } catch (ContractLockedException locked) {
            // another worker holds the contract: its idempotency state is not ours to delete
            throw locked;
        } catch (RuntimeException e) {
            try {
                idempotency.release(event.idempotencyKey());
            } catch (RuntimeException releaseFailure) {
                e.addSuppressed(releaseFailure);
            }
            throw e;
        }
    }

    /** Called when the message exhausted its deliveries and goes to the DLQ. */
    public void handleExhausted(ContractEvent event) {
        repository.findByContractNumber(event.contractNumber())
                // SENT stays for the reconciler: the provider may already hold a live envelope
                .filter(r -> r.getStatus() == ContractStatus.PENDING)
                .ifPresent(r -> {
                    r.markFailed(Instant.now(clock));
                    repository.save(r);
                });
    }

    private ProcessingOutcome previousResult(ContractEvent event, IdempotencyService.Claim claim) {
        var done = claim.previous().filter(p -> IdempotencyService.COMPLETED.equals(p.getStatus()));
        if (done.isEmpty()) {
            throw new ContractInProgressException(event.idempotencyKey());
        }
        var status = repository.findById(done.get().getContractId())
                .map(ContractRecord::getStatus)
                .orElse(ContractStatus.PENDING);
        return new ProcessingOutcome(status, true);
    }

    private ProcessingOutcome send(ContractEvent event) {
        Instant now = Instant.now(clock);
        var record = repository.findByContractNumber(event.contractNumber()).orElseGet(
                () -> repository.save(ContractRecord.pending(event, now, now.plus(signatureTtl))));
        if (record.getStatus() != ContractStatus.PENDING) {
            return new ProcessingOutcome(record.getStatus(), false);
        }
        String key = "contracts/" + event.contractNumber() + ".pdf";
        if (record.getExternalEnvelopeId() != null) {
            // envelope already created by an earlier attempt whose status update was lost
            record.markSent(record.getExternalEnvelopeId(), key, now);
            repository.save(record);
            return new ProcessingOutcome(ContractStatus.SENT, false);
        }
        byte[] pdf = event.pdfContent() != null && event.pdfContent().length > 0
                ? event.pdfContent() : SimplePdfGenerator.generate(event);
        storage.put(key, pdf);
        String envelopeId = retry.execute(() -> provider.createEnvelope(new SignatureProviderClient.EnvelopeRequest(
                record.getProvider(), event.contractNumber(), key, record.getRecipientPhone())));
        record.markSent(envelopeId, key, now);
        repository.save(record);
        return new ProcessingOutcome(ContractStatus.SENT, false);
    }
}
