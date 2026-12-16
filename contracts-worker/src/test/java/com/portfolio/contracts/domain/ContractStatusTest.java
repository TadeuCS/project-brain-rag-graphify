package com.portfolio.contracts.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static com.portfolio.contracts.TestFixtures.NOW;
import static com.portfolio.contracts.TestFixtures.record;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Máquina de estados do contrato")
class ContractStatusTest {

    @ParameterizedTest(name = "{0} -> {1} é válida")
    @CsvSource({"PENDING,SENT", "PENDING,EXPIRED", "PENDING,FAILED", "SENT,SIGNED", "SENT,EXPIRED", "SENT,FAILED"})
    @DisplayName("aceita transições válidas")
    void shouldAllowValidTransitions(ContractStatus from, ContractStatus to) {
        assertThat(from.canTransitionTo(to)).isTrue();
    }

    @ParameterizedTest(name = "{0} -> {1} é inválida")
    @CsvSource({"PENDING,SIGNED", "PENDING,PENDING", "SENT,PENDING", "SENT,SENT", "SIGNED,EXPIRED",
            "SIGNED,SENT", "EXPIRED,SIGNED", "FAILED,SENT", "FAILED,PENDING"})
    @DisplayName("rejeita transições inválidas")
    void shouldRejectInvalidTransitions(ContractStatus from, ContractStatus to) {
        assertThat(from.canTransitionTo(to)).isFalse();
    }

    @Test
    @DisplayName("registro lança exceção em transição inválida e preserva o estado")
    void shouldThrowOnInvalidRecordTransition() {
        var rec = record(ContractStatus.SIGNED);
        assertThatThrownBy(() -> rec.markExpired(Instant.now()))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("SIGNED -> EXPIRED");
        assertThat(rec.getStatus()).isEqualTo(ContractStatus.SIGNED);
    }

    @Test
    @DisplayName("markSent grava envelope e chave S3")
    void shouldStoreEnvelopeOnMarkSent() {
        var rec = record(ContractStatus.PENDING);
        rec.markSent("env-9", "contracts/CT-001.pdf", NOW);
        assertThat(rec.getStatus()).isEqualTo(ContractStatus.SENT);
        assertThat(rec.getExternalEnvelopeId()).isEqualTo("env-9");
        assertThat(rec.getS3DocumentKey()).isEqualTo("contracts/CT-001.pdf");
    }

    @Test
    @DisplayName("markSigned e markFailed seguem a máquina")
    void shouldMarkSignedAndFailed() {
        var signed = record(ContractStatus.SENT);
        signed.markSigned(NOW);
        var failed = record(ContractStatus.PENDING);
        failed.markFailed(NOW);
        assertThat(signed.getStatus()).isEqualTo(ContractStatus.SIGNED);
        assertThat(failed.getStatus()).isEqualTo(ContractStatus.FAILED);
    }

    @ParameterizedTest(name = "status do provedor {0} vira {1}")
    @CsvSource({"SIGNED,SIGNED", "completed,SIGNED", "SENT,SENT", "EXPIRED,EXPIRED", "DECLINED,FAILED", "CANCELLED,FAILED"})
    @DisplayName("mapeia status do provedor")
    void shouldMapProviderStatus(String raw, ContractStatus expected) {
        assertThat(ContractStatus.fromProvider(raw)).contains(expected);
    }

    @Test
    @DisplayName("status desconhecido ou nulo do provedor resulta vazio")
    void shouldReturnEmptyForUnknownProviderStatus() {
        assertThat(ContractStatus.fromProvider("???")).isEmpty();
        assertThat(ContractStatus.fromProvider(null)).isEmpty();
    }

    @Test
    @DisplayName("pending() cria registro PENDING com validade")
    void shouldCreatePendingRecord() {
        var rec = ContractRecord.pending(com.portfolio.contracts.TestFixtures.event(), NOW, NOW.plusSeconds(10));
        assertThat(rec.getStatus()).isEqualTo(ContractStatus.PENDING);
        assertThat(rec.getExpiresAt()).isEqualTo(NOW.plusSeconds(10));
        assertThat(rec.getContractNumber()).isEqualTo("CT-001");
    }
}
