package com.portfolio.contracts.service;

import com.portfolio.contracts.config.ContractsProperties;
import com.portfolio.contracts.config.TimeoutBudget;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Component
public class RedisContractLock implements ContractLock {

    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisContractLock(StringRedisTemplate redis, ContractsProperties props) {
        TimeoutBudget.validate(props);
        this.redis = redis;
        this.ttl = Duration.ofSeconds(props.lock().ttlSeconds());
    }

    @Override
    public <T> T withLock(String contractNumber, Supplier<T> action) {
        String key = "contracts:lock:" + contractNumber;
        String token = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, ttl))) {
            throw new ContractLockedException(contractNumber);
        }
        try {
            return action.get();
        } finally {
            // compare-and-delete: never release a lock that expired and was taken by someone else
            redis.execute(RELEASE, List.of(key), token);
        }
    }
}
