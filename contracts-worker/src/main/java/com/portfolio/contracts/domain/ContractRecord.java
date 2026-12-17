package com.portfolio.contracts.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "contract_records")
public class ContractRecord {

    @Id
    private UUID id;

    @Column(name = "contract_number", nullable = false, unique = true, length = 64)
    private String contractNumber;

    @Column(name = "customer_tier", nullable = false, length = 32)
    private String customerTier;

    @Column(name = "provider", nullable = false, length = 32)
    private String provider;

    @Column(name = "external_envelope_id", length = 128)
    private String externalEnvelopeId;

    @Column(name = "s3_document_key", length = 512)
    private String s3DocumentKey;

    @Column(name = "recipient_phone", length = 32)
    private String recipientPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ContractStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected ContractRecord() {
    }

    public ContractRecord(
            UUID id,
            String contractNumber,
            String customerTier,
            String provider,
            String externalEnvelopeId,
            String s3DocumentKey,
            String recipientPhone,
            ContractStatus status,
            Instant createdAt,
            Instant updatedAt,
            Instant expiresAt
    ) {
        this.id = id;
        this.contractNumber = contractNumber;
        this.customerTier = customerTier;
        this.provider = provider;
        this.externalEnvelopeId = externalEnvelopeId;
        this.s3DocumentKey = s3DocumentKey;
        this.recipientPhone = recipientPhone;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.expiresAt = expiresAt;
    }

    public UUID getId() {
        return id;
    }

    public String getContractNumber() {
        return contractNumber;
    }

    public String getCustomerTier() {
        return customerTier;
    }

    public String getProvider() {
        return provider;
    }

    public String getExternalEnvelopeId() {
        return externalEnvelopeId;
    }

    public String getS3DocumentKey() {
        return s3DocumentKey;
    }

    public String getRecipientPhone() {
        return recipientPhone;
    }

    public ContractStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public static ContractRecord pending(ContractEvent event, Instant now, Instant expiresAt) {
        return new ContractRecord(event.contractId(), event.contractNumber(), event.customerTier(),
                event.provider(), null, null, event.recipientPhone(), ContractStatus.PENDING, now, now, expiresAt);
    }

    public void markSent(String envelopeId, String s3Key, Instant now) {
        transitionTo(ContractStatus.SENT, now);
        this.externalEnvelopeId = envelopeId;
        this.s3DocumentKey = s3Key;
    }

    public void markSigned(Instant now) {
        transitionTo(ContractStatus.SIGNED, now);
    }

    public void markExpired(Instant now) {
        transitionTo(ContractStatus.EXPIRED, now);
    }

    public void markFailed(Instant now) {
        transitionTo(ContractStatus.FAILED, now);
    }

    public void transitionTo(ContractStatus target, Instant now) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(status, target);
        }
        this.status = target;
        this.updatedAt = now;
    }
}
