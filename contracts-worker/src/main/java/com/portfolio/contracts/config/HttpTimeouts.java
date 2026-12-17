package com.portfolio.contracts.config;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/** Applies connect and read timeouts to a {@link RestClient.Builder}; without them a hung peer blocks the worker. */
public final class HttpTimeouts {

    private HttpTimeouts() {
    }

    public static RestClient.Builder apply(RestClient.Builder builder, int connectTimeoutMs, int readTimeoutMs) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        return builder.requestFactory(factory);
    }
}
