package com.portfolio.contracts.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "contract_idempotency_keys")
/**
 * Implements {@link Persistable} because the id is assigned: without it Spring Data would {@code merge} (UPDATE) an
 * existing key instead of failing the INSERT, and the unique constraint would never protect against duplicates.
 */
public class IdempotencyKeyRecord implements Persistable<String> {

    @Id
    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "contract_id", nullable = false)
    private UUID contractId;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Transient
    private boolean isNew = true;

    protected IdempotencyKeyRecord() {
    }

    public IdempotencyKeyRecord(String idempotencyKey, UUID contractId, String status, Instant createdAt) {
        this.idempotencyKey = idempotencyKey;
        this.contractId = contractId;
        this.status = status;
        this.createdAt = createdAt;
    }

    @Override
    public String getId() {
        return idempotencyKey;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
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
