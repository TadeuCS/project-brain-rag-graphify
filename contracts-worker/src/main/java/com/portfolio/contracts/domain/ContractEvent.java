package com.portfolio.contracts.domain;

import java.util.UUID;

public record ContractEvent(
        String idempotencyKey,
        UUID contractId,
        String contractNumber,
        String customerTier,
        String provider,
        String recipientPhone,
        byte[] pdfContent
) {
}
