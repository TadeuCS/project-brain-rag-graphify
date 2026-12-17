package com.portfolio.contracts.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Verificador HMAC-SHA256")
class HmacSha256VerifierTest {

    private final HmacSha256Verifier verifier = new HmacSha256Verifier("s3cret");

    @Test
    @DisplayName("aceita assinatura correta, com ou sem prefixo sha256=")
    void shouldAcceptValidSignature() {
        String sig = verifier.sign("{\"a\":1}");
        assertThat(verifier.verify("{\"a\":1}", sig)).isTrue();
        assertThat(verifier.verify("{\"a\":1}", "sha256=" + sig.toUpperCase())).isTrue();
    }

    @Test
    @DisplayName("rejeita assinatura adulterada, corpo alterado, nula ou vazia")
    void shouldRejectInvalidSignature() {
        String sig = verifier.sign("body");
        assertThat(verifier.verify("body2", sig)).isFalse();
        assertThat(verifier.verify("body", sig.substring(1) + "0")).isFalse();
        assertThat(verifier.verify("body", null)).isFalse();
        assertThat(verifier.verify("body", "")).isFalse();
    }

    @Test
    @DisplayName("segredo vazio rejeita tudo (fail closed)")
    void shouldFailClosedWithoutSecret() {
        var empty = new HmacSha256Verifier("");
        assertThat(empty.verify("body", verifier.sign("body"))).isFalse();
        assertThat(empty.verify("body", empty.sign("body"))).isFalse();
    }
}
