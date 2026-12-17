package com.portfolio.contracts.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.contracts.RepoPaths;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Stub WireMock do provedor")
class WireMockStubContractTest {

    private static final Path STUBS = RepoPaths.infra("wiremock", "mappings", "d4sign-docusign-stubs.json");

    @Test
    @DisplayName("envelopeId é derivado do header Idempotency-Key, então repetir a chave devolve o mesmo envelope")
    void shouldDeriveEnvelopeIdFromIdempotencyKey() throws Exception {
        var create = new ObjectMapper().readTree(Files.readString(STUBS)).get("mappings").get(0);

        assertThat(create.at("/response/jsonBody/envelopeId").asText())
                .contains("{{request.headers.[Idempotency-Key]}}")
                .doesNotContain("randomValue");
    }
}
