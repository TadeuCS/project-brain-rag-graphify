package com.portfolio.contracts.infra;

import com.portfolio.contracts.RepoPaths;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Script init-aws.sh do LocalStack")
class InitAwsScriptTest {

    private static String script;

    @BeforeAll
    static void load() throws Exception {
        script = Files.readString(RepoPaths.infra("localstack", "init-aws.sh"));
    }

    @Test
    @DisplayName("define VisibilityTimeout de pelo menos 60s, o TTL do lock do worker")
    void shouldSetVisibilityTimeoutAtLeastLockTtl() {
        var matcher = Pattern.compile("VISIBILITY_TIMEOUT=\"\\$\\{[A-Z_]+:-(\\d+)}\"").matcher(script);
        assertThat(matcher.find()).as("default de VisibilityTimeout").isTrue();
        assertThat(Integer.parseInt(matcher.group(1))).isGreaterThanOrEqualTo(60);
        assertThat(script).contains("VisibilityTimeout");
    }

    @Test
    @DisplayName("create-queue não usa --attributes; atributos entram só via set-queue-attributes")
    void shouldCreateQueuesWithoutAttributesFlag() {
        for (String line : script.lines().filter(l -> l.contains("create-queue")).toList()) {
            assertThat(line).as(line).doesNotContain("--attributes");
        }
        assertThat(script).contains("set-queue-attributes");
    }
}
