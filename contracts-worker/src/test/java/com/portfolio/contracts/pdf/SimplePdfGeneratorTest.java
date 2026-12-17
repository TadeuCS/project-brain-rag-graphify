package com.portfolio.contracts.pdf;

import com.portfolio.contracts.domain.ContractEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static com.portfolio.contracts.TestFixtures.event;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Gerador de PDF simples")
class SimplePdfGeneratorTest {

    @Test
    @DisplayName("gera PDF válido contendo o número do contrato")
    void shouldGenerateValidPdf() {
        String pdf = new String(SimplePdfGenerator.generate(event()), StandardCharsets.US_ASCII);

        assertThat(pdf).startsWith("%PDF-1.4").endsWith("%%EOF\n").contains("CT-001").contains("startxref");
    }

    @Test
    @DisplayName("escapa parênteses e substitui caracteres não ASCII")
    void shouldEscapeSpecialCharacters() {
        var ev = new ContractEvent("k", event().contractId(), "CT(1)\\é", "ENT", "D4SIGN", null, null);

        String pdf = new String(SimplePdfGenerator.generate(ev), StandardCharsets.US_ASCII);

        assertThat(pdf).contains("CT\\(1\\)\\\\?");
    }
}
