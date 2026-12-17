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

    /** SQS limit is 256 KB per message; the PDF travels as base64 (4/3 growth), minus 4 KB for the other fields. */
    public static final int MAX_PDF_BYTES = (256 * 1024 - 4096) / 4 * 3;

    public ContractEvent {
        if (pdfContent != null && pdfContent.length > MAX_PDF_BYTES) {
            throw new IllegalArgumentException("pdfContent has " + pdfContent.length + " bytes; the SQS limit of 256 KB"
                    + " (base64) allows at most " + MAX_PDF_BYTES + " bytes. Send only the S3 reference for large PDFs");
        }
    }
}
