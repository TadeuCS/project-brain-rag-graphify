package com.portfolio.contracts.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;

import static com.portfolio.contracts.TestFixtures.props;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Lock distribuído por contrato")
class RedisContractLockTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private RedisContractLock lock;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        lock = new RedisContractLock(redis, props());
    }

    @Test
    @DisplayName("executa a ação com o lock e libera ao final")
    void shouldRunActionAndRelease() {
        when(ops.setIfAbsent(eq("contracts:lock:CT-001"), any(), eq(Duration.ofSeconds(30)))).thenReturn(true);

        String result = lock.withLock("CT-001", () -> "ok");

        assertThat(result).isEqualTo("ok");
        verify(redis).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("lança ContractLockedException quando outro worker detém o lock")
    void shouldFailWhenLockedByAnotherWorker() {
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);

        assertThatThrownBy(() -> lock.withLock("CT-001", () -> "x"))
                .isInstanceOf(ContractLockedException.class);
        verify(redis, never()).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("libera o lock mesmo quando a ação falha")
    void shouldReleaseOnFailure() {
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(true);

        assertThatThrownBy(() -> lock.withLock("CT-001", () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        verify(redis).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @DisplayName("TTL do lock menor que o orçamento de timeouts do provedor impede a inicialização")
    void shouldFailStartupWhenTtlBelowTimeoutBudget() {
        var p = props();
        var tight = new com.portfolio.contracts.config.ContractsProperties(p.aws(), p.provider(), p.evolutionApi(),
                p.idempotency(), p.reconciler(), p.webhook(), p.retry(),
                new com.portfolio.contracts.config.ContractsProperties.Lock(5), p.signatureTtlDays());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new RedisContractLock(redis, tight))
                .isInstanceOf(IllegalStateException.class);
    }
}
