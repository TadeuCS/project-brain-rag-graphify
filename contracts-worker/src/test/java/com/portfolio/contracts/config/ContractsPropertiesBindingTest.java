package com.portfolio.contracts.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Binding do application.yml")
class ContractsPropertiesBindingTest {

    @Test
    @DisplayName("application.yml preenche todas as propriedades com os defaults")
    void shouldBindApplicationYml() throws Exception {
        var env = new StandardEnvironment();
        env.getPropertySources().addFirst(
                new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yml")).get(0));

        var props = new Binder(ConfigurationPropertySources.get(env), new org.springframework.boot.context.properties.bind.PlaceholdersResolver() {
            @Override
            public Object resolvePlaceholders(Object value) {
                return value instanceof String s ? env.resolvePlaceholders(s) : value;
            }
        }).bind("contracts", ContractsProperties.class).get();

        assertThat(props.aws().maxReceiveCount()).isEqualTo(3);
        assertThat(props.aws().dlqUrl()).endsWith("contract-signing-events-dlq");
        assertThat(props.evolutionApi().instance()).isEqualTo("contracts-bot");
        assertThat(props.idempotency().ttlHours()).isEqualTo(24);
        assertThat(props.retry().maxAttempts()).isEqualTo(3);
        assertThat(props.signatureTtlDays()).isEqualTo(7);
        assertThat(props.provider().connectTimeoutMs()).isEqualTo(5000);
        assertThat(props.provider().readTimeoutMs()).isEqualTo(10000);
        assertThat(props.evolutionApi().connectTimeoutMs()).isEqualTo(5000);
        assertThat(props.evolutionApi().readTimeoutMs()).isEqualTo(10000);
        assertThat(props.aws().apiCallTimeoutMs()).isEqualTo(10000);
        assertThat(props.aws().apiCallAttemptTimeoutMs()).isEqualTo(5000);
        assertThat(props.reconciler().cron()).isEqualTo("0 */5 * * * *");
    }
}
