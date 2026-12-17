package com.portfolio.contracts.config;

import com.portfolio.contracts.notification.EvolutionApiClient;
import com.portfolio.contracts.provider.HttpSignatureProviderClient;
import com.portfolio.contracts.service.RetryExecutor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;

@Configuration
@EnableConfigurationProperties(ContractsProperties.class)
public class AppConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    S3Client s3Client(ContractsProperties props) {
        return S3Client.builder()
                .endpointOverride(URI.create(props.aws().endpoint()))
                .region(Region.of(props.aws().region()))
                .forcePathStyle(true)
                .overrideConfiguration(o -> o
                        .apiCallTimeout(Duration.ofMillis(props.aws().apiCallTimeoutMs()))
                        .apiCallAttemptTimeout(Duration.ofMillis(props.aws().apiCallAttemptTimeoutMs())))
                .build();
    }

    @Bean
    SqsClient sqsClient(ContractsProperties props) {
        return SqsClient.builder()
                .endpointOverride(URI.create(props.aws().endpoint()))
                .region(Region.of(props.aws().region()))
                .build();
    }

    @Bean
    HttpSignatureProviderClient signatureProviderClient(RestClient.Builder builder, ContractsProperties props) {
        var cfg = props.provider();
        return new HttpSignatureProviderClient(
                HttpTimeouts.apply(builder, cfg.connectTimeoutMs(), cfg.readTimeoutMs()), props);
    }

    @Bean
    EvolutionApiClient evolutionApiClient(RestClient.Builder builder, ContractsProperties props) {
        var cfg = props.evolutionApi();
        return new EvolutionApiClient(
                HttpTimeouts.apply(builder, cfg.connectTimeoutMs(), cfg.readTimeoutMs()), props);
    }

    @Bean
    RetryExecutor retryExecutor(ContractsProperties props) {
        var retry = props.retry();
        return new RetryExecutor(retry.maxAttempts(), Duration.ofMillis(retry.initialBackoffMs()),
                retry.multiplier(), RetryExecutor.threadSleeper());
    }
}
