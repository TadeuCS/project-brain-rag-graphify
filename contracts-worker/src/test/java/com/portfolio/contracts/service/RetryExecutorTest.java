package com.portfolio.contracts.service;

import com.portfolio.contracts.provider.ProviderRejectedException;
import com.portfolio.contracts.provider.ProviderUnavailableException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Executor de retry")
class RetryExecutorTest {

    @Test
    @DisplayName("não retenta erros permanentes")
    void shouldNotRetryPermanentErrors() {
        List<Duration> sleeps = new ArrayList<>();
        var retry = new RetryExecutor(3, Duration.ofMillis(5), 2, sleeps::add);

        assertThatThrownBy(() -> retry.execute(() -> {
            throw new ProviderRejectedException("400");
        })).isInstanceOf(ProviderRejectedException.class);
        assertThat(sleeps).isEmpty();
    }

    @Test
    @DisplayName("maxAttempts inválido vira 1 tentativa")
    void shouldClampAttempts() {
        var retry = new RetryExecutor(0, Duration.ZERO, 1, d -> { });
        int[] calls = {0};
        assertThatThrownBy(() -> retry.execute(() -> {
            calls[0]++;
            throw new ProviderUnavailableException("x", null);
        })).isInstanceOf(ProviderUnavailableException.class);
        assertThat(calls[0]).isEqualTo(1);
    }

    @Test
    @DisplayName("threadSleeper dorme de verdade e restaura interrupção")
    void shouldSleepAndRestoreInterrupt() {
        RetryExecutor.threadSleeper().accept(Duration.ofMillis(1));
        Thread.currentThread().interrupt();
        assertThatThrownBy(() -> RetryExecutor.threadSleeper().accept(Duration.ofMillis(50)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(Thread.interrupted()).isTrue();
    }
}
