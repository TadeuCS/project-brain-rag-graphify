package com.portfolio.contracts.domain;

public class InvalidStatusTransitionException extends IllegalStateException {

    public InvalidStatusTransitionException(ContractStatus from, ContractStatus to) {
        super("Invalid contract status transition: " + from + " -> " + to);
    }
}
