package com.portfolio.contracts.service;

public class ContractInProgressException extends RuntimeException {

    public ContractInProgressException(String idempotencyKey) {
        super("Event already being processed: " + idempotencyKey);
    }
}
