package com.portfolio.contracts.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.portfolio.contracts.TestFixtures.props;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Configuração dos beans")
class AppConfigTest {

    @Test
    @DisplayName("cliente S3 usa os timeouts configurados")
    void shouldApplyConfiguredS3Timeouts() {
        try (var s3 = new AppConfig().s3Client(props())) {
            var override = s3.serviceClientConfiguration().overrideConfiguration();

            assertThat(override.apiCallTimeout()).contains(Duration.ofMillis(4000));
            assertThat(override.apiCallAttemptTimeout()).contains(Duration.ofMillis(2000));
        }
    }
}
