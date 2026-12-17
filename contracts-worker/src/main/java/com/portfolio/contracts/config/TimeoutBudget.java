package com.portfolio.contracts.config;

/**
 * The S3 upload and the provider call run while holding the contract lock. If the upload plus all provider
 * attempts and backoff can outlast the lock TTL, the lock expires mid-call and a second worker may start the same contract.
 */
public final class TimeoutBudget {

    private TimeoutBudget() {
    }

    public static void validate(ContractsProperties props) {
        var provider = props.provider();
        var retry = props.retry();
        int attempts = Math.max(1, retry.maxAttempts());
        long worstCaseMs = attempts * ((long) provider.connectTimeoutMs() + provider.readTimeoutMs());
        double backoff = retry.initialBackoffMs();
        for (int i = 1; i < attempts; i++) {
            worstCaseMs += (long) backoff;
            backoff *= retry.multiplier();
        }
        long s3Ms = props.aws().apiCallTimeoutMs();
        worstCaseMs += s3Ms;
        long ttlMs = props.lock().ttlSeconds() * 1000L;
        if (worstCaseMs >= ttlMs) {
            throw new IllegalStateException("Provider + S3 worst case (" + worstCaseMs + " ms: " + attempts
                    + " attempts x (connect + read timeout) + backoff + " + s3Ms + " ms S3 upload) must be lower than the lock TTL (" + ttlMs
                    + " ms); raise contracts.lock.ttl-seconds or lower the timeouts/attempts");
        }
    }
}
