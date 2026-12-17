package com.portfolio.contracts.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Evento de contrato")
class ContractEventTest {

    private static ContractEvent withPdf(int bytes) {
        return new ContractEvent("k", UUID.randomUUID(), "CT-1", "T", "D4SIGN", "55", new byte[bytes]);
    }

    @Test
    @DisplayName("PDF que cabe no limite de 256 KB do SQS em base64 é aceito")
    void shouldAcceptPdfWithinSqsLimit() {
        assertThatCode(() -> withPdf(ContractEvent.MAX_PDF_BYTES)).doesNotThrowAnyException();
        assertThat(java.util.Base64.getEncoder().encodeToString(new byte[ContractEvent.MAX_PDF_BYTES]).length())
                .isLessThanOrEqualTo(256 * 1024);
    }

    @Test
    @DisplayName("PDF acima do limite falha com mensagem clara")
    void shouldRejectPdfAboveSqsLimit() {
        assertThatThrownBy(() -> withPdf(ContractEvent.MAX_PDF_BYTES + 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("256 KB")
                .hasMessageContaining("S3");
    }

    @Test
    @DisplayName("evento sem PDF é aceito")
    void shouldAcceptEventWithoutPdf() {
        assertThatCode(() -> new ContractEvent("k", UUID.randomUUID(), "CT-1", "T", "D4SIGN", "55", null))
                .doesNotThrowAnyException();
    }
}
