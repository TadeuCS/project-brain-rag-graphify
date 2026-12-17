package com.portfolio.contracts.service;

import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.notification.EvolutionApiClient;
import com.portfolio.contracts.repository.ContractRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Single entry point for status changes coming from webhooks and the reconciler. */
@Service
public class ContractStatusService {

    private static final Logger log = LoggerFactory.getLogger(ContractStatusService.class);

    private final ContractRecordRepository repository;
    private final ContractLock lock;
    private final EvolutionApiClient whatsapp;
    private final Clock clock;

    public ContractStatusService(ContractRecordRepository repository, ContractLock lock,
                                 EvolutionApiClient whatsapp, Clock clock) {
        this.repository = repository;
        this.lock = lock;
        this.whatsapp = whatsapp;
        this.clock = clock;
    }

    /** Returns true only when the status actually changed (repeated calls are no-ops). */
    public boolean apply(UUID contractId, ContractStatus target) {
        var initial = repository.findById(contractId);
        if (initial.isEmpty()) {
            return false;
        }
        boolean changed = lock.withLock(initial.get().getContractNumber(), () -> change(contractId, target));
        if (changed) {
            repository.findById(contractId).ifPresent(r -> notify(r, target));
        }
        return changed;
    }

    private boolean change(UUID contractId, ContractStatus target) {
        // reload inside the lock: another worker may have changed the record meanwhile
        var record = repository.findById(contractId).orElse(null);
        if (record == null || record.getStatus() == target || !record.getStatus().canTransitionTo(target)) {
            return false;
        }
        record.transitionTo(target, Instant.now(clock));
        repository.save(record);
        return true;
    }

    private void notify(ContractRecord record, ContractStatus status) {
        String phone = record.getRecipientPhone();
        if (phone == null || phone.isBlank()) {
            return;
        }
        String text = switch (status) {
            case SIGNED -> "Contrato " + record.getContractNumber() + " assinado com sucesso.";
            case EXPIRED -> "O contrato " + record.getContractNumber() + " expirou sem assinatura.";
            case FAILED -> "Não foi possível concluir o contrato " + record.getContractNumber() + ".";
            default -> null;
        };
        if (text == null) {
            return;
        }
        try {
            whatsapp.sendText(phone, text);
        } catch (RuntimeException e) {
            log.warn("WhatsApp notification failed for contract {}", record.getContractNumber(), e);
        }
    }
}
