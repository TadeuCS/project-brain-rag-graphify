package com.portfolio.contracts.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.portfolio.contracts.domain.ContractStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Contrato openapi do GET /contracts")
class ContractsOpenApiContractTest {

    private static Map<String, Object> schemas;

    @SuppressWarnings("unchecked")
    @BeforeAll
    static void load() throws Exception {
        Map<String, Object> doc = new Yaml().load(Files.readString(Path.of("openapi.yaml")));
        schemas = (Map<String, Object>) ((Map<String, Object>) doc.get("components")).get("schemas");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> schema(String name) {
        return (Map<String, Object>) schemas.get(name);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> properties(String name) {
        return (Map<String, Object>) schema(name).get("properties");
    }

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    @DisplayName("o JSON do DTO tem exatamente as propriedades do schema ContractSummary, e todas as required")
    void shouldSerializeExactlyTheDocumentedFields() throws Exception {
        var summary = new ContractSummary("CT-1", "ENTERPRISE", ContractStatus.SENT, null, Instant.parse("2026-12-10T14:30:00Z"));

        var json = MAPPER.readTree(MAPPER.writeValueAsString(summary));

        Set<String> fields = new java.util.HashSet<>();
        json.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).isEqualTo(properties("ContractSummary").keySet());
        assertThat((List<String>) schema("ContractSummary").get("required")).containsExactlyInAnyOrderElementsOf(fields);
        assertThat(json.get("updatedAt").asText()).isEqualTo("2026-12-10T14:30:00Z");
    }

    @Test
    @DisplayName("o enum de status do schema é igual ao enum ContractStatus")
    @SuppressWarnings("unchecked")
    void shouldMatchStatusEnum() {
        var status = (Map<String, Object>) properties("ContractSummary").get("status");
        assertThat((List<String>) status.get("enum"))
                .containsExactlyElementsOf(Arrays.stream(ContractStatus.values()).map(Enum::name).toList());
    }

    @Test
    @DisplayName("a página tem as propriedades do schema ContractPage")
    void shouldSerializeThePageEnvelope() throws Exception {
        var page = new ContractsController.ContractPage(List.of(), 0, 20, 0);

        var json = MAPPER.readTree(MAPPER.writeValueAsString(page));

        Set<String> fields = new java.util.HashSet<>();
        json.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).isEqualTo(properties("ContractPage").keySet());
    }

    @Test
    @DisplayName("os limites de size do schema coincidem com o controller")
    @SuppressWarnings("unchecked")
    void shouldMatchSizeLimits() throws Exception {
        Map<String, Object> doc = new Yaml().load(Files.readString(Path.of("openapi.yaml")));
        var paths = (Map<String, Object>) doc.get("paths");
        var get = (Map<String, Object>) ((Map<String, Object>) paths.get("/contracts")).get("get");
        var size = ((List<Map<String, Object>>) get.get("parameters")).stream()
                .filter(p -> "size".equals(p.get("name"))).findFirst().orElseThrow();
        var s = (Map<String, Object>) size.get("schema");
        assertThat(s.get("maximum")).isEqualTo(ContractsController.MAX_SIZE);
        assertThat(s.get("minimum")).isEqualTo(1);
    }
}
