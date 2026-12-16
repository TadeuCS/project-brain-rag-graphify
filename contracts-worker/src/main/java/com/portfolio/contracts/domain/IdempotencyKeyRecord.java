package com.portfolio.contracts.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "contract_idempotency_keys")
public class IdempotencyKeyRecord {

    @Id
    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "contract_id", nullable = false)
    private UUID contractId;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyKeyRecord() {
    }

    public IdempotencyKeyRecord(String idempotencyKey, UUID contractId, String status, Instant createdAt) {
        this.idempotencyKey = idempotencyKey;
        this.contractId = contractId;
        this.status = status;
        this.createdAt = createdAt;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public UUID getContractId() {
        return contractId;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void restartProcessing(Instant now) {
        this.status = "PROCESSING";
        this.createdAt = now;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
