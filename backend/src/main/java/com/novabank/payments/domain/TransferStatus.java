package com.novabank.payments.domain;

import java.util.Set;

/** SPEC-010 ajoutera {@code PENDING_CONFIRMATION}, pour un virement préparé par l'IA. */
public enum TransferStatus {
    CREATED, PENDING_SCA, EXECUTED, REJECTED, EXPIRED;

    private Set<TransferStatus> next() {
        return switch (this) {
            case CREATED -> Set.of(PENDING_SCA, EXECUTED, REJECTED);
            case PENDING_SCA -> Set.of(EXECUTED, REJECTED, EXPIRED);
            case EXECUTED, REJECTED, EXPIRED -> Set.of();
        };
    }

    TransferStatus to(TransferStatus target) {
        if (!next().contains(target)) {
            throw new IllegalStateException("Virement : passage de %s à %s impossible".formatted(this, target));
        }
        return target;
    }
}
