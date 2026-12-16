package com.portfolio.contracts.web;

import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.repository.ContractRecordRepository;
import com.portfolio.contracts.service.ContractLockedException;
import com.portfolio.contracts.service.ContractStatusService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static com.portfolio.contracts.TestFixtures.props;
import static com.portfolio.contracts.TestFixtures.record;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Webhook de assinatura")
class SignatureWebhookControllerTest {

    private final HmacSha256Verifier verifier = new HmacSha256Verifier("s3cret");
    private ContractRecordRepository repo;
    private ContractStatusService statusService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        repo = mock(ContractRecordRepository.class);
        statusService = mock(ContractStatusService.class);
        var controller = new SignatureWebhookController(props(), new com.fasterxml.jackson.databind.ObjectMapper(),
                repo, statusService);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    private org.springframework.test.web.servlet.ResultActions send(String body, String signature) throws Exception {
        var req = post("/webhooks/signature").contentType(MediaType.APPLICATION_JSON).content(body);
        if (signature != null) {
            req = req.header("X-Signature", signature);
        }
        return mvc.perform(req);
    }

    private static final String SIGNED = "{\"envelopeId\":\"env-1\",\"status\":\"SIGNED\"}";

    @Test
    @DisplayName("HMAC inválido retorna 401 e não altera nada")
    void shouldReturn401ForInvalidHmac() throws Exception {
        send(SIGNED, "deadbeef").andExpect(status().isUnauthorized());
        send(SIGNED, null).andExpect(status().isUnauthorized());
        verify(statusService, never()).apply(any(), any());
    }

    @Test
    @DisplayName("HMAC válido atualiza o status para SIGNED")
    void shouldApplyStatusWithValidHmac() throws Exception {
        var rec = record(ContractStatus.SENT);
        when(repo.findByExternalEnvelopeId("env-1")).thenReturn(Optional.of(rec));
        when(statusService.apply(rec.getId(), ContractStatus.SIGNED)).thenReturn(true);

        send(SIGNED, verifier.sign(SIGNED)).andExpect(status().isOk()).andExpect(jsonPath("$.changed").value(true));
    }

    @Test
    @DisplayName("webhook repetido responde 200 com changed=false")
    void shouldBeIdempotentOnRepeatedWebhook() throws Exception {
        var rec = record(ContractStatus.SIGNED);
        when(repo.findByExternalEnvelopeId("env-1")).thenReturn(Optional.of(rec));
        when(statusService.apply(rec.getId(), ContractStatus.SIGNED)).thenReturn(false);

        send(SIGNED, verifier.sign(SIGNED)).andExpect(status().isOk()).andExpect(jsonPath("$.changed").value(false));
    }

    @Test
    @DisplayName("envelope desconhecido retorna 404")
    void shouldReturn404ForUnknownEnvelope() throws Exception {
        when(repo.findByExternalEnvelopeId("env-1")).thenReturn(Optional.empty());
        send(SIGNED, verifier.sign(SIGNED)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("status desconhecido ou JSON inválido retornam 400")
    void shouldReturn400ForBadPayload() throws Exception {
        String unknown = "{\"envelopeId\":\"env-1\",\"status\":\"WAT\"}";
        send(unknown, verifier.sign(unknown)).andExpect(status().isBadRequest());
        String broken = "{oops";
        send(broken, verifier.sign(broken)).andExpect(status().isBadRequest());
        String noId = "{\"status\":\"SIGNED\"}";
        send(noId, verifier.sign(noId)).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("contrato bloqueado por outro worker retorna 503 para o provedor tentar de novo")
    void shouldReturn503WhenLocked() throws Exception {
        var rec = record(ContractStatus.SENT);
        when(repo.findByExternalEnvelopeId("env-1")).thenReturn(Optional.of(rec));
        when(statusService.apply(any(), any())).thenThrow(new ContractLockedException("CT-001"));

        send(SIGNED, verifier.sign(SIGNED)).andExpect(status().isServiceUnavailable());
    }

    @Test
    @DisplayName("HMAC é calculado sobre os bytes brutos: corpo UTF-8 com acento é aceito")
    void shouldVerifyHmacOverRawUtf8Bytes() throws Exception {
        String body = "{\"envelopeId\":\"env-ç\",\"status\":\"SIGNED\"}";
        var rec = record(ContractStatus.SENT);
        when(repo.findByExternalEnvelopeId("env-ç")).thenReturn(Optional.of(rec));
        when(statusService.apply(rec.getId(), ContractStatus.SIGNED)).thenReturn(true);

        // content type without charset: a String body would be decoded as ISO-8859-1 and break the HMAC
        mvc.perform(post("/webhooks/signature").contentType(MediaType.TEXT_PLAIN)
                        .content(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .header("X-Signature", verifier.sign(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changed").value(true));
    }
}
