package com.portfolio.contracts.provider;

/** Transient provider failure (5xx or I/O): safe to retry. */
public class ProviderUnavailableException extends RuntimeException {

    public ProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
