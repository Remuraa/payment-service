package com.estudos.paymentservice.domain;

import java.util.Set;

public enum PaymentStatus {
    PENDING,
    PROCESSING,
    APPROVED,
    DECLINED,
    CANCELLED,
    REFUND_PENDING,
    REFUNDED;

    public Set<PaymentStatus> allowedTransitions() {
        return switch (this) {
            case PENDING -> Set.of(PROCESSING, CANCELLED);
            case PROCESSING -> Set.of(APPROVED, DECLINED, CANCELLED);
            case APPROVED -> Set.of(REFUND_PENDING);
            case REFUND_PENDING -> Set.of(REFUNDED);
            case DECLINED, CANCELLED, REFUNDED -> Set.of();
        };
    }

    public boolean canTransitionTo(PaymentStatus target) {
        return allowedTransitions().contains(target);
    }
}
