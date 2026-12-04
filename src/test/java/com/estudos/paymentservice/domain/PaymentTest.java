package com.estudos.paymentservice.domain;

import com.estudos.paymentservice.exception.InvalidPaymentStateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Instant;

import static com.estudos.paymentservice.domain.PaymentStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private static final Instant LEASE = NOW.plusSeconds(60);
    private static final Instant LATER = NOW.plusSeconds(300);

    @Test
    void startsPendingAndDue() {
        Payment payment = pending();

        assertThat(payment.getStatus()).isEqualTo(PENDING);
        assertThat(payment.getAmount()).isEqualTo(new BigDecimal("30.00"));
        assertThat(payment.isDue(NOW)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1.00"})
    void rejectsNonPositiveAmount(String amount) {
        assertThatThrownBy(() -> Payment.pending(1L, 2L, new BigDecimal(amount), NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void neverRoundsTheAmount() {
        assertThatThrownBy(() -> Payment.pending(1L, 2L, new BigDecimal("10.005"), NOW))
                .isInstanceOf(ArithmeticException.class);
    }

    @Test
    void attemptMovesToProcessingAndReservesUntilLeaseExpires() {
        Payment payment = processing();

        assertThat(payment.getStatus()).isEqualTo(PROCESSING);
        assertThat(payment.getAttempts()).isEqualTo(1);
        assertThat(payment.isDue(LEASE.minusMillis(1))).isFalse();
        assertThat(payment.isDue(LEASE)).isTrue();   // worker caiu: outro assume
        assertThatThrownBy(() -> payment.startAttempt(NOW, LEASE)).isInstanceOf(InvalidPaymentStateException.class);
    }

    @Test
    void rejectsLeaseInThePast() {
        assertThatThrownBy(() -> pending().startAttempt(NOW, NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void approvalEndsGatewayWork() {
        Payment payment = processing();

        payment.approve("gw-1", NOW);

        assertThat(payment.getStatus()).isEqualTo(APPROVED);
        assertThat(payment.getGatewayReference()).isEqualTo("gw-1");
        assertNoGatewayWork(payment);
    }

    @Test
    void declineKeepsReasonAndEndsGatewayWork() {
        Payment payment = processing();

        payment.decline("x".repeat(300));

        assertThat(payment.getStatus()).isEqualTo(DECLINED);
        assertThat(payment.getDeclineReason()).hasSize(255);
        assertNoGatewayWork(payment);
    }

    @Test
    void communicationFailureNeverDeclinesAndSchedulesRetry() {
        Payment payment = processing();

        payment.recordFailure("x".repeat(1500), LATER);

        assertThat(payment.getStatus()).isEqualTo(PROCESSING);
        assertThat(payment.getLastError()).hasSize(1000);
        assertThat(payment.isDue(LATER.minusMillis(1))).isFalse();
        assertThat(payment.isDue(LATER)).isTrue();

        payment.startAttempt(LATER, LATER.plusSeconds(60));
        assertThat(payment.getAttempts()).isEqualTo(2);
    }

    @Test
    void integrationErrorKeepsStatusAndStopsAutomaticRetry() {
        Payment payment = processing();

        payment.flagForReview("401");

        assertThat(payment.getStatus()).isEqualTo(PROCESSING);
        assertThat(payment.isNeedsReview()).isTrue();
        assertThat(payment.isDue(LATER)).isFalse();
    }

    @Test
    void cancellingBeforeAnyAttemptCancelsWithoutGateway() {
        Payment payment = pending();

        payment.requestCancellation(NOW);

        assertThat(payment.getStatus()).isEqualTo(CANCELLED);
        assertNoGatewayWork(payment);
    }

    @Test
    void cancellingDuringChargeOnlyRecordsIntentionAndKeepsReservation() {
        Payment payment = processing();

        payment.requestCancellation(NOW);

        assertThat(payment.getStatus()).isEqualTo(PROCESSING);
        assertThat(payment.isCancelRequested()).isTrue();
        assertThat(payment.getLockedUntil()).isEqualTo(LEASE);
        assertThat(payment.isDue(LEASE)).isTrue();
    }

    @Test
    void repeatedCancellationDoesNotSkipTheBackoff() {
        Payment payment = processing();
        payment.requestCancellation(NOW);
        payment.recordFailure("timeout", LATER);

        payment.requestCancellation(NOW.plusSeconds(1));

        assertThat(payment.getNextAttemptAt()).isEqualTo(LATER);
        assertThat(payment.getCancelRequestedAt()).isEqualTo(NOW);
    }

    @Test
    void cancellationPutsFlaggedPaymentBackInTheQueue() {
        Payment payment = processing();
        payment.flagForReview("401");

        payment.requestCancellation(LATER);

        assertThat(payment.isDue(LATER)).isTrue();
    }

    @Test
    void approvalAfterCancellationGoesStraightToRefund() {
        Payment payment = processing();
        payment.requestCancellation(NOW);

        payment.approve("gw-1", LATER);

        assertThat(payment.getStatus()).isEqualTo(REFUND_PENDING);
        assertThat(payment.getGatewayReference()).isEqualTo("gw-1");
        assertThat(payment.getAttempts()).isZero();
        assertThat(payment.isDue(LATER)).isTrue();
    }

    @Test
    void declineAfterCancellationIsFinal() {
        Payment payment = processing();
        payment.requestCancellation(NOW);

        payment.decline("sem saldo");

        assertThat(payment.getStatus()).isEqualTo(DECLINED);
    }

    @Test
    void voidedKeyCancelsOnlyWhenCancellationWasRequested() {
        Payment payment = processing();
        assertThatThrownBy(payment::confirmNotCharged).isInstanceOf(InvalidPaymentStateException.class);
        assertThat(payment.getStatus()).isEqualTo(PROCESSING);

        payment.requestCancellation(NOW);
        payment.confirmNotCharged();

        assertThat(payment.getStatus()).isEqualTo(CANCELLED);
        assertNoGatewayWork(payment);
    }

    @Test
    void refundRetriesOnFailureUntilCompleted() {
        Payment payment = approved();
        payment.requestCancellation(NOW);
        payment.startAttempt(NOW, LEASE);
        payment.recordFailure("503", LATER);
        assertThat(payment.getStatus()).isEqualTo(REFUND_PENDING);

        payment.startAttempt(LATER, LATER.plusSeconds(60));
        payment.completeRefund();

        assertThat(payment.getStatus()).isEqualTo(REFUNDED);
        assertNoGatewayWork(payment);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"DECLINED", "CANCELLED", "REFUND_PENDING", "REFUNDED"})
    void cancellingFinishedOrRefundingPaymentChangesNothing(PaymentStatus status) {
        Payment payment = in(status);

        payment.requestCancellation(LATER);

        assertThat(payment.getStatus()).isEqualTo(status);
        assertThat(payment.getCancelRequestedAt()).isNotEqualTo(LATER);
    }

    @Test
    void cancellationThatArrivesFirstBlocksTheCharge() {
        Payment payment = Payment.cancelledBeforeCreation(1L, 2L, new BigDecimal("30.00"), NOW);

        assertThat(payment.getStatus()).isEqualTo(CANCELLED);
        assertNoGatewayWork(payment);
        assertThatThrownBy(() -> payment.startAttempt(NOW, LEASE)).isInstanceOf(InvalidPaymentStateException.class);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = "PROCESSING", mode = EnumSource.Mode.EXCLUDE)
    void onlyProcessingAcceptsGatewayResult(PaymentStatus status) {
        assertThatThrownBy(() -> in(status).approve("gw-2", NOW)).isInstanceOf(InvalidPaymentStateException.class);
        assertThatThrownBy(() -> in(status).decline("x")).isInstanceOf(InvalidPaymentStateException.class);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = "REFUND_PENDING", mode = EnumSource.Mode.EXCLUDE)
    void onlyRefundPendingCompletesRefund(PaymentStatus status) {
        assertThatThrownBy(() -> in(status).completeRefund()).isInstanceOf(InvalidPaymentStateException.class);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"PROCESSING", "REFUND_PENDING"}, mode = EnumSource.Mode.EXCLUDE)
    void failuresAreOnlyAcceptedInFlight(PaymentStatus status) {
        assertThatThrownBy(() -> in(status).recordFailure("x", LATER)).isInstanceOf(InvalidPaymentStateException.class);
        assertThatThrownBy(() -> in(status).flagForReview("x")).isInstanceOf(InvalidPaymentStateException.class);
    }

    private static void assertNoGatewayWork(Payment payment) {
        assertThat(payment.getNextAttemptAt()).isNull();
        assertThat(payment.getLockedUntil()).isNull();
        assertThat(payment.isDue(Instant.MAX)).isFalse();
    }

    private static Payment pending() {
        return Payment.pending(1L, 2L, new BigDecimal("30"), NOW);
    }

    private static Payment processing() {
        Payment payment = pending();
        payment.startAttempt(NOW, LEASE);
        return payment;
    }

    private static Payment approved() {
        Payment payment = processing();
        payment.approve("gw-1", NOW);
        return payment;
    }

    private static Payment in(PaymentStatus status) {
        Payment payment = switch (status) {
            case PENDING, CANCELLED -> pending();
            case PROCESSING, DECLINED -> processing();
            case APPROVED, REFUND_PENDING, REFUNDED -> approved();
        };
        switch (status) {
            case DECLINED -> payment.decline("sem saldo");
            case CANCELLED, REFUND_PENDING, REFUNDED -> payment.requestCancellation(NOW);
            default -> { }
        }
        if (status == REFUNDED) {
            payment.completeRefund();
        }
        assertThat(payment.getStatus()).isEqualTo(status);
        return payment;
    }
}
