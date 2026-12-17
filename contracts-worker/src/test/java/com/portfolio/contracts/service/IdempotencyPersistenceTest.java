package com.portfolio.contracts.service;

import com.portfolio.contracts.repository.IdempotencyKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.UUID;

import static com.portfolio.contracts.TestFixtures.CLOCK;
import static com.portfolio.contracts.TestFixtures.props;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Banco H2 real (schema criado só neste perfil de teste): prova a garantia durável sem mockar a exceção. */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Idempotência contra um banco real")
class IdempotencyPersistenceTest {

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private IdempotencyKeyRepository repository;

    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private IdempotencyService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        repository.deleteAll();
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        service = new IdempotencyService(redis, repository, props(), CLOCK);
    }

    @Test
    @DisplayName("duplicata COMPLETED devolve o resultado anterior mesmo sem a chave no Redis")
    void shouldReturnPreviousResultWhenRedisKeyIsLost() {
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(true);
        assertThat(service.claim("k1", ID).duplicate()).isFalse();
        service.complete("k1");

        var second = service.claim("k1", ID);

        assertThat(second.duplicate()).isTrue();
        assertThat(second.previous()).hasValueSatisfying(
                previous -> assertThat(previous.getStatus()).isEqualTo(IdempotencyService.COMPLETED));
    }

    @Test
    @DisplayName("inserir a mesma chave duas vezes não sobrescreve o registro existente")
    void shouldNotOverwriteExistingKey() {
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(true);

        assertThat(service.claim("k2", ID).duplicate()).isFalse();
        var second = service.claim("k2", ID);

        assertThat(second.duplicate()).isTrue();
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("chave órfã no Redis, sem linha no banco, é reassumida em vez de ficar presa")
    void shouldReassumeOrphanKeyAgainstRealDatabase() {
        when(ops.setIfAbsent(any(), any(), any(Duration.class))).thenReturn(false);

        var claim = service.claim("k3", ID);

        assertThat(claim.duplicate()).isFalse();
        assertThat(repository.existsById("k3")).isTrue();
    }
}
