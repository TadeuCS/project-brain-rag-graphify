package com.portfolio.contracts.provider;

import com.portfolio.contracts.config.ContractsProperties;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Component
public class HttpSignatureProviderClient implements SignatureProviderClient {

    private final RestClient client;

    public HttpSignatureProviderClient(RestClient.Builder builder, ContractsProperties props) {
        this.client = builder.baseUrl(props.provider().baseUrl()).build();
    }

    @Override
    public String createEnvelope(EnvelopeRequest request) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("contractNumber", request.contractNumber());
        payload.put("documentKey", request.documentKey());
        if (request.recipientPhone() != null) {
            payload.put("recipientPhone", request.recipientPhone());
        }
        Map<?, ?> body = call(() -> client.post()
                .uri("/api/v1/{provider}/envelopes", path(request.provider()))
                .contentType(MediaType.APPLICATION_JSON)
                // stable per contract: lets the provider deduplicate a retry after a lost response or failed save
                .header("Idempotency-Key", request.contractNumber())
                .body(payload)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> raise(res.getStatusCode()))
                .body(Map.class));
        Object id = body == null ? null : body.get("envelopeId");
        if (id == null) {
            throw new ProviderRejectedException("Provider response without envelopeId");
        }
        return id.toString();
    }

    @Override
    public String getEnvelopeStatus(String provider, String envelopeId) {
        Map<?, ?> body = call(() -> client.get()
                .uri("/api/v1/{provider}/envelopes/{id}", path(provider), envelopeId)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> raise(res.getStatusCode()))
                .body(Map.class));
        Object status = body == null ? null : body.get("status");
        return status == null ? null : status.toString();
    }

    private static String path(String provider) {
        return provider.toLowerCase(Locale.ROOT);
    }

    private static void raise(HttpStatusCode status) {
        if (status.is5xxServerError()) {
            throw new ProviderUnavailableException("Provider returned " + status.value(), null);
        }
        throw new ProviderRejectedException("Provider returned " + status.value());
    }

    private static <T> T call(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ResourceAccessException e) {
            throw new ProviderUnavailableException("Provider unreachable", e);
        }
    }
}
