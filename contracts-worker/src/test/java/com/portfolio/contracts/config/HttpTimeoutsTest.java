package com.portfolio.contracts.config;

import com.portfolio.contracts.provider.HttpSignatureProviderClient;
import com.portfolio.contracts.provider.ProviderUnavailableException;
import com.portfolio.contracts.provider.SignatureProviderClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.ServerSocket;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Timeouts HTTP e orçamento do lock")
class HttpTimeoutsTest {

    @Test
    @DisplayName("servidor que não responde estoura o readTimeout como ProviderUnavailableException")
    void shouldFailFastWhenServerNeverResponds() throws Exception {
        try (var silent = new ServerSocket(0)) {
            var base = TestPropsHolder.withProviderUrl("http://localhost:" + silent.getLocalPort(), 200, 300);
            var client = new HttpSignatureProviderClient(
                    HttpTimeouts.apply(RestClient.builder(), 200, 300), base);

            long start = System.nanoTime();
            assertThatThrownBy(() -> client.createEnvelope(
                    new SignatureProviderClient.EnvelopeRequest("D4SIGN", "CT-1", "k.pdf", "55")))
                    .isInstanceOf(ProviderUnavailableException.class);

            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        }
    }

    @Test
    @DisplayName("tentativas x timeouts + backoff abaixo do TTL do lock é aceito")
    void shouldAcceptBudgetBelowLockTtl() {
        // 3 x (1s + 2s) + 10ms + 20ms = 9.03s < 30s
        TimeoutBudget.validate(TestPropsHolder.base());
    }

    @Test
    @DisplayName("tentativas x timeouts + backoff acima do TTL do lock falha no startup")
    void shouldRejectBudgetAboveLockTtl() {
        var p = TestPropsHolder.base();
        var tight = new ContractsProperties(p.aws(), p.provider(), p.evolutionApi(), p.idempotency(),
                p.reconciler(), p.webhook(), p.retry(), new ContractsProperties.Lock(9), p.signatureTtlDays());

        assertThatThrownBy(() -> TimeoutBudget.validate(tight))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lock");
    }

    @Test
    @DisplayName("timeouts ausentes (0) assumem os defaults de 5s e 10s")
    void shouldDefaultTimeouts() {
        assertThat(new ContractsProperties.Provider("u", 0, 0).connectTimeoutMs()).isEqualTo(5000);
        assertThat(new ContractsProperties.Provider("u", 0, 0).readTimeoutMs()).isEqualTo(10000);
        assertThat(new ContractsProperties.EvolutionApi("u", "k", "i", 0, 0).readTimeoutMs()).isEqualTo(10000);
    }

    @Test
    @DisplayName("o put no S3 entra no orçamento: provedor + S3 acima do TTL do lock falha no startup")
    void shouldCountS3PutInLockBudget() {
        var p = TestPropsHolder.base();
        // provedor: 9,03s; com S3 de 10s: 19,03s >= 15s
        var tight = new ContractsProperties(
                new ContractsProperties.Aws(p.aws().endpoint(), p.aws().region(), p.aws().s3Bucket(),
                        p.aws().sqsQueueUrl(), p.aws().dlqUrl(), 3, 0, 10_000, 5_000),
                p.provider(), p.evolutionApi(), p.idempotency(), p.reconciler(), p.webhook(), p.retry(),
                new ContractsProperties.Lock(15), p.signatureTtlDays());

        assertThatThrownBy(() -> TimeoutBudget.validate(tight))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("S3");
    }

    @Test
    @DisplayName("timeouts do S3 ausentes (0) assumem 10s no total e 5s por tentativa")
    void shouldDefaultAwsTimeouts() {
        var aws = new ContractsProperties.Aws("e", "r", "b", "q", "d", 3, 0, 0, 0);

        assertThat(aws.apiCallTimeoutMs()).isEqualTo(10_000);
        assertThat(aws.apiCallAttemptTimeoutMs()).isEqualTo(5_000);
    }
}
