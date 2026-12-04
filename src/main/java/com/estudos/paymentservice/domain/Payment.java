package com.estudos.paymentservice.domain;

import com.estudos.paymentservice.exception.InvalidPaymentStateException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    private static final int MAX_ERROR_LENGTH = 1000;
    private static final int MAX_REASON_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false, updatable = false)
    private Long orderId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private Long customerId;

    @Column(nullable = false, updatable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "gateway_reference", length = 100)
    private String gatewayReference;

    @Column(name = "decline_reason", length = MAX_REASON_LENGTH)
    private String declineReason;

    @Column(nullable = false)
    private int attempts;

    /** Quando o worker deve agir. Nulo: não há nada a fazer no gateway. */
    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    /** Erro de integração: fora da retentativa automática até alguém olhar. */
    @Column(name = "needs_review", nullable = false)
    private boolean needsReview;

    @Column(name = "cancel_requested_at")
    private Instant cancelRequestedAt;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private Payment(Long orderId, Long customerId, BigDecimal amount, PaymentStatus status) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("O valor do pagamento deve ser positivo: " + amount);
        }
        this.orderId = orderId;
        this.customerId = customerId;
        // UNNECESSARY: um valor com mais de 2 casas é erro de quem enviou, nunca arredondamos dinheiro
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.status = status;
    }

    public static Payment pending(Long orderId, Long customerId, BigDecimal amount, Instant now) {
        Payment payment = new Payment(orderId, customerId, amount, PaymentStatus.PENDING);
        payment.nextAttemptAt = now;
        return payment;
    }

    /** O cancelamento chegou antes do ORDER_CREATED: a marca impede que o pedido seja cobrado depois. */
    public static Payment cancelledBeforeCreation(Long orderId, Long customerId, BigDecimal amount, Instant now) {
        Payment payment = new Payment(orderId, customerId, amount, PaymentStatus.CANCELLED);
        payment.cancelRequestedAt = now;
        return payment;
    }

    /**
     * Reserva o pagamento para um worker. PENDING vira PROCESSING aqui, antes do envio: se o
     * processo cair no meio, o resultado é tratado como desconhecido e consultado no gateway.
     */
    public void startAttempt(Instant now, Instant leaseUntil) {
        if (!isDue(now)) {
            throw new InvalidPaymentStateException("Pagamento do pedido %d não está disponível para tentativa (%s)"
                    .formatted(orderId, status));
        }
        if (!leaseUntil.isAfter(now)) {
            throw new IllegalArgumentException("A reserva deve terminar no futuro");
        }
        if (status == PaymentStatus.PENDING) {
            transitionTo(PaymentStatus.PROCESSING);
        }
        attempts++;
        lockedUntil = leaseUntil;
    }

    public boolean isDue(Instant now) {
        return !needsReview
                && nextAttemptAt != null && !nextAttemptAt.isAfter(now)
                && (lockedUntil == null || !lockedUntil.isAfter(now));
    }

    public boolean isCancelRequested() {
        return cancelRequestedAt != null;
    }

    /** Aprovado pelo gateway. Se o cancelamento já foi pedido, segue direto para o estorno. */
    public void approve(String reference, Instant now) {
        transitionTo(PaymentStatus.APPROVED);
        gatewayReference = reference;
        finishGatewayWork();
        if (isCancelRequested()) {
            startRefund(now);
        }
    }

    public void decline(String reason) {
        transitionTo(PaymentStatus.DECLINED);
        declineReason = truncate(reason, MAX_REASON_LENGTH);
        finishGatewayWork();
    }

    /** Cancelamento do pedido. Pode ser chamado mais de uma vez: repetir não tem efeito. */
    public void requestCancellation(Instant now) {
        switch (status) {
            case PENDING -> {
                cancelRequestedAt = now;
                transitionTo(PaymentStatus.CANCELLED);
                finishGatewayWork();
            }
            case PROCESSING -> {
                if (!isCancelRequested()) {
                    cancelRequestedAt = now;
                    needsReview = false;
                    nextAttemptAt = now;   // consulta o quanto antes, respeitando a reserva em curso
                }
            }
            case APPROVED -> {
                cancelRequestedAt = now;
                startRefund(now);
            }
            case DECLINED, CANCELLED, REFUND_PENDING, REFUNDED -> {
                // já encerrado ou já em estorno
            }
        }
    }

    /** O gateway não tem a cobrança e invalidou a chave: nada foi nem será cobrado. */
    public void confirmNotCharged() {
        if (!isCancelRequested()) {
            throw new InvalidPaymentStateException(
                    "Pagamento do pedido %d não tem cancelamento solicitado".formatted(orderId));
        }
        transitionTo(PaymentStatus.CANCELLED);
        finishGatewayWork();
    }

    public void completeRefund() {
        transitionTo(PaymentStatus.REFUNDED);
        finishGatewayWork();
    }

    /** Falha de comunicação: mantém o status e agenda nova tentativa. */
    public void recordFailure(String error, Instant retryAt) {
        requireInFlight();
        lastError = truncate(error, MAX_ERROR_LENGTH);
        nextAttemptAt = retryAt;
        lockedUntil = null;
    }

    /** Erro de integração (400, 401, 403): mantém o status e sai da retentativa automática. */
    public void flagForReview(String error) {
        requireInFlight();
        lastError = truncate(error, MAX_ERROR_LENGTH);
        needsReview = true;
        lockedUntil = null;
    }

    private void startRefund(Instant now) {
        transitionTo(PaymentStatus.REFUND_PENDING);
        attempts = 0;   // o estorno tem a sua própria contagem (e o seu próprio backoff)
        nextAttemptAt = now;
    }

    private void finishGatewayWork() {
        nextAttemptAt = null;
        lockedUntil = null;
        lastError = null;
        needsReview = false;
    }

    private void requireInFlight() {
        if (status != PaymentStatus.PROCESSING && status != PaymentStatus.REFUND_PENDING) {
            throw new InvalidPaymentStateException(
                    "Pagamento do pedido %d não está em andamento (%s)".formatted(orderId, status));
        }
    }

    private void transitionTo(PaymentStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidPaymentStateException("Transição de pagamento inválida: %s -> %s. Permitidas: %s"
                    .formatted(status, target, status.allowedTransitions()));
        }
        status = target;
    }

    private static String truncate(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
