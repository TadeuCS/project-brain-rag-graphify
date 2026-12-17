package com.portfolio.contracts.service;

import java.util.function.Supplier;

public interface ContractLock {

    /** Runs the action holding an exclusive lock for the contract number, or throws {@link ContractLockedException}. */
    <T> T withLock(String contractNumber, Supplier<T> action);
}
