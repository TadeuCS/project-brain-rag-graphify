package com.portfolio.contracts.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static com.portfolio.contracts.TestFixtures.props;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("Cliente Evolution API")
class EvolutionApiClientTest {

    @Test
    @DisplayName("envia texto com apikey e número")
    void shouldSendText() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        var client = new EvolutionApiClient(builder, props());
        server.expect(requestTo("http://evolution/message/sendText/bot"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("apikey", "key"))
                .andExpect(jsonPath("$.number").value("5511"))
                .andExpect(jsonPath("$.text").value("oi"))
                .andRespond(withSuccess());

        client.sendText("5511", "oi");

        server.verify();
    }
}
