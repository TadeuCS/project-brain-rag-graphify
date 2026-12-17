package com.portfolio.contracts.web;

import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;

import java.time.Instant;

/** Public view of a contract: no internal ids, phone numbers or storage keys. */
public record ContractSummary(
        String contractNumber,
        String customerTier,
        ContractStatus status,
        String externalEnvelopeId,
        Instant updatedAt
) {

    public static ContractSummary from(ContractRecord record) {
        return new ContractSummary(record.getContractNumber(), record.getCustomerTier(), record.getStatus(),
                record.getExternalEnvelopeId(), record.getUpdatedAt());
    }
}
