package com.portfolio.contracts.provider;

/** Permanent provider failure (4xx): retrying will not help. */
public class ProviderRejectedException extends RuntimeException {

    public ProviderRejectedException(String message) {
        super(message);
    }
}
