package com.portfolio.contracts.service;

import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.provider.ProviderRejectedException;
import com.portfolio.contracts.provider.SignatureProviderClient;
import com.portfolio.contracts.repository.ContractRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/** Fixes contracts whose webhook never arrived and expires overdue ones. */
@Component
public class ContractReconciler {

    private static final Logger log = LoggerFactory.getLogger(ContractReconciler.class);

    private final ContractRecordRepository repository;
    private final SignatureProviderClient provider;
    private final RetryExecutor retry;
    private final ContractStatusService statusService;
    private final Clock clock;

    public ContractReconciler(ContractRecordRepository repository, SignatureProviderClient provider,
                              RetryExecutor retry, ContractStatusService statusService, Clock clock) {
        this.repository = repository;
        this.provider = provider;
        this.retry = retry;
        this.statusService = statusService;
        this.clock = clock;
    }

    @Scheduled(cron = "${contracts.reconciler.cron}")
    public void reconcile() {
        int changed = reconcileAll();
        log.info("Reconciliation finished, {} contract(s) updated", changed);
    }

    /** Returns how many contracts changed status. */
    public int reconcileAll() {
        int changed = 0;
        for (ContractRecord record : repository.findByStatusIn(List.of(ContractStatus.PENDING, ContractStatus.SENT))) {
            try {
                if (reconcileOne(record)) {
                    changed++;
                }
            } catch (RuntimeException e) {
                log.warn("Reconciliation failed for contract {}", record.getContractNumber(), e);
            }
        }
        return changed;
    }

    private boolean reconcileOne(ContractRecord record) {
        if (record.getStatus() == ContractStatus.SENT && record.getExternalEnvelopeId() != null) {
            try {
                String raw = retry.execute(() -> provider.getEnvelopeStatus(record.getProvider(), record.getExternalEnvelopeId()));
                var remote = ContractStatus.fromProvider(raw).filter(s -> s != ContractStatus.SENT);
                if (remote.isPresent() && statusService.apply(record.getId(), remote.get())) {
                    return true;
                }
            } catch (ProviderRejectedException rejected) {
                // 4xx will not heal by retrying; fall through to expiry. ProviderUnavailableException still aborts
                // (fail-safe: never expire while the provider may have a final answer we cannot read)
                log.warn("Provider rejected status query for contract {}", record.getContractNumber());
            }
        }
        // the provider has the final say; only expire when it reports nothing final
        return record.getExpiresAt().isBefore(Instant.now(clock))
                && statusService.apply(record.getId(), ContractStatus.EXPIRED);
    }
}
