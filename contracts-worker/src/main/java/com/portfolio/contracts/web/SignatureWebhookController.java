package com.portfolio.contracts.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.contracts.config.ContractsProperties;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.repository.ContractRecordRepository;
import com.portfolio.contracts.service.ContractLockedException;
import com.portfolio.contracts.service.ContractStatusService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class SignatureWebhookController {

    private final HmacSha256Verifier verifier;
    private final ObjectMapper mapper;
    private final ContractRecordRepository repository;
    private final ContractStatusService statusService;

    public SignatureWebhookController(ContractsProperties props, ObjectMapper mapper,
                                      ContractRecordRepository repository, ContractStatusService statusService) {
        this.verifier = new HmacSha256Verifier(props.webhook().hmacSecret());
        this.mapper = mapper;
        this.repository = repository;
        this.statusService = statusService;
    }

    @PostMapping("/webhooks/signature")
    public ResponseEntity<Map<String, Object>> receive(
            @RequestBody byte[] body,
            @RequestHeader(value = "X-Signature", required = false) String signature) {
        if (!verifier.verify(body, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "invalid signature"));
        }
        JsonNode json;
        try {
            json = mapper.readTree(body);
        } catch (Exception e) {
            return bad("invalid json");
        }
        String envelopeId = json.path("envelopeId").asText("");
        var target = ContractStatus.fromProvider(json.path("status").asText(null));
        if (envelopeId.isBlank() || target.isEmpty()) {
            return bad("envelopeId and a known status are required");
        }
        return repository.findByExternalEnvelopeId(envelopeId)
                .map(record -> ResponseEntity.ok(Map.<String, Object>of(
                        "changed", statusService.apply(record.getId(), target.get()))))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "unknown envelope")));
    }

    @ExceptionHandler(ContractLockedException.class)
    ResponseEntity<Map<String, Object>> locked() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "contract busy, retry"));
    }

    private static ResponseEntity<Map<String, Object>> bad(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}
