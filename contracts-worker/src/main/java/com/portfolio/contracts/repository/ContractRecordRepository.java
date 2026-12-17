package com.portfolio.contracts.repository;

import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContractRecordRepository extends JpaRepository<ContractRecord, UUID> {

    List<ContractRecord> findByStatusIn(List<ContractStatus> statuses);

    Optional<ContractRecord> findByContractNumber(String contractNumber);

    Optional<ContractRecord> findByExternalEnvelopeId(String externalEnvelopeId);
}
