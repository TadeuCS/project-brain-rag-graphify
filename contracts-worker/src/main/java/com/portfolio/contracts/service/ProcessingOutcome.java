package com.portfolio.contracts.service;

import com.portfolio.contracts.domain.ContractStatus;

public record ProcessingOutcome(ContractStatus status, boolean duplicate) {
}
