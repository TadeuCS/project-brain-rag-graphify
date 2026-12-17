package com.portfolio.contracts;

import com.portfolio.contracts.config.ContractsProperties;
import com.portfolio.contracts.domain.ContractEvent;
import com.portfolio.contracts.domain.ContractRecord;
import com.portfolio.contracts.domain.ContractStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

public final class TestFixtures {

    public static final Instant NOW = Instant.parse("2026-12-16T12:00:00Z");
    public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private TestFixtures() {
    }

    public static ContractsProperties props() {
        return new ContractsProperties(
                new ContractsProperties.Aws("http://aws", "us-east-1", "bucket", "http://q/main",
                        "http://q/dlq", 3, 0, 4000, 2000),
                new ContractsProperties.Provider("http://provider", 1000, 2000),
                new ContractsProperties.EvolutionApi("http://evolution", "key", "bot", 1000, 2000),
                new ContractsProperties.Idempotency(24),
                new ContractsProperties.Reconciler("0 */5 * * * *"),
                new ContractsProperties.Webhook("s3cret"),
                new ContractsProperties.Retry(3, 10, 2.0),
                new ContractsProperties.Lock(30),
                7);
    }

    public static ContractEvent event() {
        return new ContractEvent("idem-1", UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "CT-001", "ENTERPRISE", "D4SIGN", "5511999990000", null);
    }

    public static ContractRecord record(ContractStatus status) {
        return new ContractRecord(event().contractId(), "CT-001", "ENTERPRISE", "D4SIGN",
                status == ContractStatus.PENDING ? null : "env-1", null, "5511999990000",
                status, NOW.minusSeconds(3600), NOW.minusSeconds(3600), NOW.plusSeconds(86400));
    }
}
