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
    public static final int DEFAULT_CONNECT_TIMEOUT_MS = 5_000;
    public static final int DEFAULT_READ_TIMEOUT_MS = 10_000;
    public static final int DEFAULT_S3_CALL_TIMEOUT_MS = 10_000;
    public static final int DEFAULT_S3_ATTEMPT_TIMEOUT_MS = 5_000;

    /** The S3 timeouts bound the document upload, which runs while the contract lock is held. */
    public record Aws(String endpoint, String region, String s3Bucket, String sqsQueueUrl,
                      String dlqUrl, int maxReceiveCount, int waitTimeSeconds,
                      int apiCallTimeoutMs, int apiCallAttemptTimeoutMs) {
        public Aws {
            apiCallTimeoutMs = apiCallTimeoutMs > 0 ? apiCallTimeoutMs : DEFAULT_S3_CALL_TIMEOUT_MS;
            apiCallAttemptTimeoutMs = apiCallAttemptTimeoutMs > 0 ? apiCallAttemptTimeoutMs
                    : DEFAULT_S3_ATTEMPT_TIMEOUT_MS;
        }
    }

    public record Provider(String baseUrl, int connectTimeoutMs, int readTimeoutMs) {
        public Provider {
            connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
            readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : DEFAULT_READ_TIMEOUT_MS;
        }
    }

    public record EvolutionApi(String baseUrl, String apiKey, String instance, int connectTimeoutMs,
                               int readTimeoutMs) {
        public EvolutionApi {
            connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
            readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : DEFAULT_READ_TIMEOUT_MS;
        }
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
