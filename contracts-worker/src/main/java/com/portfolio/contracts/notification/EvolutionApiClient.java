package com.portfolio.contracts.notification;

import com.portfolio.contracts.config.ContractsProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/** Sends WhatsApp messages through Evolution API. */
@Component
public class EvolutionApiClient {

    private final RestClient client;
    private final String instance;

    public EvolutionApiClient(RestClient.Builder builder, ContractsProperties props) {
        var cfg = props.evolutionApi();
        this.client = builder.baseUrl(cfg.baseUrl()).defaultHeader("apikey", cfg.apiKey()).build();
        this.instance = cfg.instance();
    }

    public void sendText(String phone, String text) {
        client.post()
                .uri("/message/sendText/{instance}", instance)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("number", phone, "text", text))
                .retrieve()
                .toBodilessEntity();
    }
}
