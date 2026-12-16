package com.portfolio.contracts.service;

import com.portfolio.contracts.config.ContractsProperties;
import com.portfolio.contracts.domain.IdempotencyKeyRecord;
import com.portfolio.contracts.repository.IdempotencyKeyRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Redis SETNX for the fast path, unique constraint in Postgres as the durable guarantee. */
@Service
public class IdempotencyService {

    public static final String PROCESSING = "PROCESSING";
    public static final String COMPLETED = "COMPLETED";

    public record Claim(boolean duplicate, Optional<IdempotencyKeyRecord> previous) {
    }

    private final StringRedisTemplate redis;
    private final IdempotencyKeyRepository repository;
    private final Duration ttl;
    /** A PROCESSING key older than this belongs to a dead worker (2x the lock TTL) and can be taken over. */
    private final Duration staleAfter;
    private final Clock clock;

    public IdempotencyService(StringRedisTemplate redis, IdempotencyKeyRepository repository,
                              ContractsProperties props, Clock clock) {
        this.redis = redis;
        this.repository = repository;
        this.ttl = Duration.ofHours(props.idempotency().ttlHours());
        this.staleAfter = Duration.ofSeconds(2L * props.lock().ttlSeconds());
        this.clock = clock;
    }

    public Claim claim(String key, UUID contractId) {
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(redisKey(key), "1", ttl))) {
            return duplicateOrTakeover(key);
        }
        try {
            repository.saveAndFlush(new IdempotencyKeyRecord(key, contractId, PROCESSING, Instant.now(clock)));
            return new Claim(false, Optional.empty());
        } catch (DataIntegrityViolationException duplicate) {
            return duplicateOrTakeover(key);
        } catch (RuntimeException e) {
            redis.delete(redisKey(key));
            throw e;
        }
    }

    private Claim duplicateOrTakeover(String key) {
        var previous = repository.findById(key);
        var now = Instant.now(clock);
        var stale = previous.filter(p -> PROCESSING.equals(p.getStatus())
                && p.getCreatedAt().plus(staleAfter).isBefore(now));
        if (stale.isEmpty()) {
            return new Claim(true, previous);
        }
        stale.get().restartProcessing(now);
        repository.saveAndFlush(stale.get());
        redis.opsForValue().set(redisKey(key), "1", ttl);
        return new Claim(false, Optional.empty());
    }

    public void complete(String key) {
        repository.findById(key).ifPresent(record -> {
            record.setStatus(COMPLETED);
            repository.save(record);
        });
    }

    /** Frees the key after a failed attempt so the redelivered message can retry. Completed keys are kept. */
    public void release(String key) {
        redis.delete(redisKey(key));
        repository.findById(key)
                .filter(record -> PROCESSING.equals(record.getStatus()))
                .ifPresent(repository::delete);
    }

    private static String redisKey(String key) {
        return "contracts:idem:" + key;
    }
}
