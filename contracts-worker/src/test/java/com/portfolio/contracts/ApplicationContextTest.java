package com.portfolio.contracts;

import com.portfolio.contracts.config.TimeoutBudget;
import com.portfolio.contracts.provider.SignatureProviderClient;
import com.portfolio.contracts.service.ContractLock;
import com.portfolio.contracts.service.ContractProcessor;
import com.portfolio.contracts.config.ContractsProperties;
import com.portfolio.contracts.repository.ContractRecordRepository;
import com.portfolio.contracts.repository.IdempotencyKeyRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Sobe o contexto real (varredura do pacote, AppConfig e application.yml) sem Postgres/Redis: só os repositórios e o
 * Redis são substituídos. O endpoint da AWS aponta para uma porta fechada para o poll agendado falhar rápido.
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude="
                + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "contracts.aws.endpoint=http://localhost:1"
})
@DisplayName("Contexto da aplicação")
class ApplicationContextTest {

    @MockBean
    private StringRedisTemplate redis;
    @MockBean
    private ContractRecordRepository contracts;
    @MockBean
    private IdempotencyKeyRepository idempotencyKeys;

    @Autowired
    private ApplicationContext context;
    @Autowired
    private ContractsProperties props;

    @Test
    @DisplayName("os beans principais sobem com a configuração real")
    void shouldStartWiredBeans() {
        assertThat(context.getBean(ContractProcessor.class)).isNotNull();
        assertThat(context.getBean(ContractLock.class)).isNotNull();
        assertThat(context.getBean(SignatureProviderClient.class)).isNotNull();
    }

    @Test
    @DisplayName("o orçamento de timeouts do application.yml cabe no TTL do lock")
    void shouldValidateTimeoutBudgetOfRealConfiguration() {
        assertThatCode(() -> TimeoutBudget.validate(props)).doesNotThrowAnyException();
    }
}
