package com.portfolio.contracts.provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;

import static com.portfolio.contracts.TestFixtures.props;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("Cliente HTTP do provedor de assinatura")
class HttpSignatureProviderClientTest {

    private MockRestServiceServer server;
    private HttpSignatureProviderClient client;
    private final SignatureProviderClient.EnvelopeRequest request =
            new SignatureProviderClient.EnvelopeRequest("D4SIGN", "CT-001", "contracts/CT-001.pdf", "5511");

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpSignatureProviderClient(builder, props());
    }

    @Test
    @DisplayName("cria envelope com POST e devolve o envelopeId")
    void shouldCreateEnvelope() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.contractNumber").value("CT-001"))
                .andRespond(withSuccess("{\"envelopeId\":\"env-9\"}", MediaType.APPLICATION_JSON));

        assertThat(client.createEnvelope(request)).isEqualTo("env-9");
        server.verify();
    }

    @Test
    @DisplayName("5xx vira ProviderUnavailableException (retentável)")
    void shouldMapServerErrorToUnavailable() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes")).andRespond(withServerError());

        assertThatThrownBy(() -> client.createEnvelope(request)).isInstanceOf(ProviderUnavailableException.class);
    }

    @Test
    @DisplayName("4xx vira ProviderRejectedException (não retentável)")
    void shouldMapClientErrorToRejected() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes")).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> client.createEnvelope(request)).isInstanceOf(ProviderRejectedException.class);
    }

    @Test
    @DisplayName("falha de I/O vira ProviderUnavailableException")
    void shouldMapIoFailureToUnavailable() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes"))
                .andRespond(request -> { throw new IOException("reset"); });

        assertThatThrownBy(() -> client.createEnvelope(request)).isInstanceOf(ProviderUnavailableException.class);
    }

    @Test
    @DisplayName("resposta sem envelopeId é rejeitada")
    void shouldRejectMissingEnvelopeId() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.createEnvelope(request)).isInstanceOf(ProviderRejectedException.class);
    }

    @Test
    @DisplayName("consulta o status do envelope")
    void shouldGetEnvelopeStatus() {
        server.expect(requestTo("http://provider/api/v1/docusign/envelopes/env-9"))
                .andRespond(withSuccess("{\"status\":\"SIGNED\"}", MediaType.APPLICATION_JSON));

        assertThat(client.getEnvelopeStatus("DOCUSIGN", "env-9")).isEqualTo("SIGNED");
    }

    @Test
    @DisplayName("consulta sem status devolve null")
    void shouldReturnNullWhenStatusMissing() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes/env-9"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(client.getEnvelopeStatus("D4SIGN", "env-9")).isNull();
    }

    @Test
    @DisplayName("envia o número do contrato como Idempotency-Key para o provedor deduplicar")
    void shouldSendIdempotencyKeyHeader() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes"))
                .andExpect(header("Idempotency-Key", "CT-001"))
                .andRespond(withSuccess("{\"envelopeId\":\"env-9\"}", MediaType.APPLICATION_JSON));

        client.createEnvelope(request);

        server.verify();
    }

    @Test
    @DisplayName("telefone nulo é omitido do corpo em vez de enviar a string null")
    void shouldOmitNullRecipientPhone() {
        server.expect(requestTo("http://provider/api/v1/d4sign/envelopes"))
                .andExpect(jsonPath("$.recipientPhone").doesNotExist())
                .andRespond(withSuccess("{\"envelopeId\":\"env-9\"}", MediaType.APPLICATION_JSON));

        client.createEnvelope(new SignatureProviderClient.EnvelopeRequest("D4SIGN", "CT-001", "k.pdf", null));

        server.verify();
    }
}
