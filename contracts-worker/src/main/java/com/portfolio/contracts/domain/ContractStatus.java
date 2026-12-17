package com.portfolio.contracts.domain;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

public enum ContractStatus {
    PENDING,
    SENT,
    SIGNED,
    EXPIRED,
    FAILED;

    public Set<ContractStatus> allowedTargets() {
        return switch (this) {
            case PENDING -> EnumSet.of(SENT, EXPIRED, FAILED);
            case SENT -> EnumSet.of(SIGNED, EXPIRED, FAILED);
            case SIGNED, EXPIRED, FAILED -> EnumSet.noneOf(ContractStatus.class);
        };
    }

    public boolean canTransitionTo(ContractStatus target) {
        return allowedTargets().contains(target);
    }

    /** Maps a status string reported by the signature provider; empty when unknown. */
    public static Optional<ContractStatus> fromProvider(String providerStatus) {
        if (providerStatus == null) {
            return Optional.empty();
        }
        return switch (providerStatus.trim().toUpperCase()) {
            case "SENT", "PENDING" -> Optional.of(SENT);
            case "SIGNED", "COMPLETED" -> Optional.of(SIGNED);
            case "EXPIRED" -> Optional.of(EXPIRED);
            case "FAILED", "DECLINED", "CANCELED", "CANCELLED", "REJECTED" -> Optional.of(FAILED);
            default -> Optional.empty();
        };
    }
}
