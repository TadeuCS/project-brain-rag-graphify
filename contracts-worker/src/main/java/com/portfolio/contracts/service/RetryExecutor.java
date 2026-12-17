package com.portfolio.contracts.service;

import com.portfolio.contracts.provider.ProviderUnavailableException;

import java.time.Duration;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Retries only transient provider failures, with exponential backoff. */
public class RetryExecutor {

    private final int maxAttempts;
    private final Duration initialBackoff;
    private final double multiplier;
    private final Consumer<Duration> sleeper;

    public RetryExecutor(int maxAttempts, Duration initialBackoff, double multiplier, Consumer<Duration> sleeper) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.initialBackoff = initialBackoff;
        this.multiplier = multiplier;
        this.sleeper = sleeper;
    }

    public static Consumer<Duration> threadSleeper() {
        return d -> {
            try {
                Thread.sleep(d.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted during backoff", e);
            }
        };
    }

    public <T> T execute(Supplier<T> action) {
        Duration backoff = initialBackoff;
        for (int attempt = 1; ; attempt++) {
            try {
                return action.get();
            } catch (ProviderUnavailableException e) {
                if (attempt >= maxAttempts) {
                    throw e;
                }
                sleeper.accept(backoff);
                backoff = Duration.ofMillis((long) (backoff.toMillis() * multiplier));
            }
        }
    }
}
