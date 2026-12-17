package com.portfolio.contracts.service;

import com.portfolio.contracts.domain.IdempotencyKeyRecord;
import com.portfolio.contracts.repository.IdempotencyKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static com.portfolio.contracts.TestFixtures.CLOCK;
import static com.portfolio.contracts.TestFixtures.NOW;
import static com.portfolio.contracts.TestFixtures.props;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Serviço de idempotência")
class IdempotencyServiceTest {

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private IdempotencyKeyRepository repo;
    private IdempotencyService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        repo = mock(IdempotencyKeyRepository.class);
        when(redis.opsForValue()).thenReturn(ops);
        service = new IdempotencyService(redis, repo, props(), CLOCK);
    }

    @Test
    @DisplayName("primeira chamada reserva a chave no Redis com TTL e grava no Postgres")
    void shouldClaimNewKey() {
        when(ops.setIfAbsent("contracts:idem:k1", "1", Duration.ofHours(24))).thenReturn(true);

        var claim = service.claim("k1", ID);

        assertThat(claim.duplicate()).isFalse();
        verify(repo).saveAndFlush(any(IdempotencyKeyRecord.class));
    }

    @Test
    @DisplayName("chave já presente no Redis é duplicada e devolve o registro anterior")
    void shouldReturnPreviousWhenRedisHasKey() {
        var previous = new IdempotencyKeyRecord("k1", ID, "COMPLETED", NOW);
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);
        when(repo.findById("k1")).thenReturn(Optional.of(previous));

        var claim = service.claim("k1", ID);

        assertThat(claim.duplicate()).isTrue();
        assertThat(claim.previous()).contains(previous);
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("constraint única do Postgres captura duplicata quando o Redis expirou")
    void shouldDetectDuplicateByDatabaseConstraint() {
        var previous = new IdempotencyKeyRecord("k1", ID, "COMPLETED", NOW);
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(true);
        when(repo.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));
        when(repo.findById("k1")).thenReturn(Optional.of(previous));

        var claim = service.claim("k1", ID);

        assertThat(claim.duplicate()).isTrue();
        assertThat(claim.previous()).contains(previous);
    }

    @Test
    @DisplayName("falha inesperada ao gravar libera a chave do Redis")
    void shouldReleaseRedisKeyOnUnexpectedFailure() {
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(true);
        when(repo.saveAndFlush(any())).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.claim("k1", ID)).isInstanceOf(IllegalStateException.class);
        verify(redis).delete("contracts:idem:k1");
    }

    @Test
    @DisplayName("complete marca o registro como COMPLETED")
    void shouldCompleteRecord() {
        var rec = new IdempotencyKeyRecord("k1", ID, "PROCESSING", NOW);
        when(repo.findById("k1")).thenReturn(Optional.of(rec));

        service.complete("k1");

        assertThat(rec.getStatus()).isEqualTo(IdempotencyService.COMPLETED);
        verify(repo).save(rec);
    }

    @Test
    @DisplayName("release apaga Redis e registro em processamento")
    void shouldReleaseProcessingRecord() {
        var rec = new IdempotencyKeyRecord("k1", ID, "PROCESSING", NOW);
        when(repo.findById("k1")).thenReturn(Optional.of(rec));

        service.release("k1");

        verify(redis).delete("contracts:idem:k1");
        verify(repo).delete(rec);
    }

    @Test
    @DisplayName("release não apaga registro já concluído")
    void shouldKeepCompletedRecordOnRelease() {
        var rec = new IdempotencyKeyRecord("k1", ID, "COMPLETED", NOW);
        when(repo.findById("k1")).thenReturn(Optional.of(rec));

        service.release("k1");

        verify(repo, never()).delete(any());
    }

    @Test
    @DisplayName("chave PROCESSING antiga (worker morreu) é reassumida")
    void shouldTakeOverStaleProcessingKey() {
        var stale = new IdempotencyKeyRecord("k1", ID, "PROCESSING", NOW.minusSeconds(61));
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);
        when(repo.findById("k1")).thenReturn(Optional.of(stale));

        var claim = service.claim("k1", ID);

        assertThat(claim.duplicate()).isFalse();
        assertThat(stale.getCreatedAt()).isEqualTo(NOW);
        verify(repo).saveAndFlush(stale);
        verify(ops).set("contracts:idem:k1", "1", Duration.ofHours(24));
    }

    @Test
    @DisplayName("chave PROCESSING recente continua bloqueando")
    void shouldKeepBlockingRecentProcessingKey() {
        var recent = new IdempotencyKeyRecord("k1", ID, "PROCESSING", NOW.minusSeconds(59));
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);
        when(repo.findById("k1")).thenReturn(Optional.of(recent));

        var claim = service.claim("k1", ID);

        assertThat(claim.duplicate()).isTrue();
        assertThat(recent.getCreatedAt()).isEqualTo(NOW.minusSeconds(59));
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("chave PROCESSING antiga detectada pela constraint do Postgres também é reassumida")
    void shouldTakeOverStaleKeyFoundByConstraint() {
        var stale = new IdempotencyKeyRecord("k1", ID, "PROCESSING", NOW.minusSeconds(3600));
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(true);
        when(repo.saveAndFlush(any(IdempotencyKeyRecord.class)))
                .thenThrow(new DataIntegrityViolationException("dup"))
                .thenAnswer(i -> i.getArgument(0));
        when(repo.findById("k1")).thenReturn(Optional.of(stale));

        assertThat(service.claim("k1", ID).duplicate()).isFalse();
        assertThat(stale.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("chave COMPLETED antiga nunca é reassumida")
    void shouldNeverTakeOverCompletedKey() {
        var done = new IdempotencyKeyRecord("k1", ID, "COMPLETED", NOW.minusSeconds(999999));
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);
        when(repo.findById("k1")).thenReturn(Optional.of(done));

        assertThat(service.claim("k1", ID).duplicate()).isTrue();
    }

    @Test
    @DisplayName("chave órfã no Redis (sem registro no Postgres) é reassumida e gravada")
    void shouldReassumeOrphanRedisKey() {
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);
        when(repo.findById("k1")).thenReturn(Optional.empty());

        var claim = service.claim("k1", ID);

        assertThat(claim.duplicate()).isFalse();
        verify(repo).saveAndFlush(any(IdempotencyKeyRecord.class));
    }

    @Test
    @DisplayName("chave órfã no Redis perde a corrida para outra transação e vira duplicata")
    void shouldReportDuplicateWhenOrphanReassumptionLosesRace() {
        var winner = new IdempotencyKeyRecord("k1", ID, "PROCESSING", NOW);
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);
        when(repo.findById("k1")).thenReturn(Optional.empty()).thenReturn(Optional.of(winner));
        when(repo.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        var claim = service.claim("k1", ID);

        assertThat(claim.duplicate()).isTrue();
        assertThat(claim.previous()).contains(winner);
    }
}
