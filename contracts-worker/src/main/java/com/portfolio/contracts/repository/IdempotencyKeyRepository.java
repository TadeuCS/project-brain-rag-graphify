package com.portfolio.contracts.repository;

import com.portfolio.contracts.domain.IdempotencyKeyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKeyRecord, String> {

    boolean existsByIdempotencyKey(String idempotencyKey);
}
