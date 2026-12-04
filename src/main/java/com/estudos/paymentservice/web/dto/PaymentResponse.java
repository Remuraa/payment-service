package com.estudos.paymentservice.web.dto;

import com.estudos.paymentservice.domain.Payment;
import com.estudos.paymentservice.domain.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
        Long id,
        Long orderId,
        Long customerId,
        BigDecimal amount,
        PaymentStatus status,
        String declineReason,
        Instant createdAt,
        Instant updatedAt
) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getCustomerId(),
                payment.getAmount(),
                payment.getStatus(),
                payment.getDeclineReason(),
                payment.getCreatedAt(),
                payment.getUpdatedAt());
    }
}
