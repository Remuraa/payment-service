package com.estudos.paymentservice.repository;

import com.estudos.paymentservice.domain.Payment;
import com.estudos.paymentservice.domain.PaymentStatus;
import com.estudos.paymentservice.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentRepositoryIT extends AbstractIntegrationTest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Autowired
    private PaymentRepository repository;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void clean() {
        repository.deleteAll();
    }

    @Test
    void roundTripsAllRetryFields() {
        Payment payment = pending(1L);
        payment.startAttempt(NOW, NOW.plusSeconds(60));
        payment.requestCancellation(NOW);
        payment.flagForReview("401");
        repository.save(payment);

        Payment found = repository.findByOrderId(1L).orElseThrow();

        assertThat(found.getStatus()).isEqualTo(PaymentStatus.PROCESSING);
        assertThat(found.getAmount()).isEqualTo(new BigDecimal("30.00"));
        assertThat(found.getAttempts()).isEqualTo(1);
        assertThat(found.getNextAttemptAt()).isEqualTo(NOW);
        assertThat(found.getCancelRequestedAt()).isEqualTo(NOW);
        assertThat(found.isNeedsReview()).isTrue();
        assertThat(found.getLastError()).isEqualTo("401");
    }

    @Test
    void databaseRejectsSecondPaymentForSameOrder() {
        repository.save(pending(1L));

        Payment duplicate = pending(1L);
        assertThatThrownBy(() -> repository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRejectsNonPositiveAmount() {
        Long id = repository.save(pending(1L)).getId();

        var update = jdbcClient.sql("UPDATE payments SET amount = 0 WHERE id = ?").param(id);
        assertThatThrownBy(update::update).hasMessageContaining("chk_payments_amount");
    }

    @Test
    void onlyOneOfTwoWorkersReservesThePayment() {
        Long id = repository.save(pending(1L)).getId();
        Payment workerA = repository.findById(id).orElseThrow();
        Payment workerB = repository.findById(id).orElseThrow();
        workerA.startAttempt(NOW, NOW.plusSeconds(60));
        workerB.startAttempt(NOW, NOW.plusSeconds(60));

        repository.saveAndFlush(workerA);

        assertThatThrownBy(() -> repository.saveAndFlush(workerB))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    private static Payment pending(Long orderId) {
        return Payment.pending(orderId, 2L, new BigDecimal("30.00"), NOW);
    }
}
