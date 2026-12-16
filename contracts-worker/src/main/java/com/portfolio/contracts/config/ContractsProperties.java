package com.portfolio.contracts.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("contracts")
public record ContractsProperties(
        Aws aws,
        Provider provider,
        EvolutionApi evolutionApi,
        Idempotency idempotency,
        Reconciler reconciler,
        Webhook webhook,
        Retry retry,
        Lock lock,
        int signatureTtlDays
) {
    public record Aws(String endpoint, String region, String s3Bucket, String sqsQueueUrl,
                      String dlqUrl, int maxReceiveCount, int waitTimeSeconds) {
    }

    public record Provider(String baseUrl) {
    }

    public record EvolutionApi(String baseUrl, String apiKey, String instance) {
    }

    public record Idempotency(int ttlHours) {
    }

    public record Reconciler(String cron) {
    }

    public record Webhook(String hmacSecret) {
    }

    public record Retry(int maxAttempts, long initialBackoffMs, double multiplier) {
    }

    public record Lock(int ttlSeconds) {
    }
}
