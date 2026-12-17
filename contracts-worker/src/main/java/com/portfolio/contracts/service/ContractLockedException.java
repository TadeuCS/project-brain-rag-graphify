package com.portfolio.contracts.service;

public class ContractLockedException extends RuntimeException {

    public ContractLockedException(String contractNumber) {
        super("Contract is locked by another worker: " + contractNumber);
    }
}
