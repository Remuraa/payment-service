package com.estudos.paymentservice.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static com.estudos.paymentservice.domain.PaymentStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

class PaymentStatusTest {

    private static final Map<PaymentStatus, Set<PaymentStatus>> EXPECTED = Map.of(
            PENDING, Set.of(PROCESSING, CANCELLED),
            PROCESSING, Set.of(APPROVED, DECLINED, CANCELLED),
            APPROVED, Set.of(REFUND_PENDING),
            REFUND_PENDING, Set.of(REFUNDED),
            DECLINED, Set.of(),
            CANCELLED, Set.of(),
            REFUNDED, Set.of());

    /** As 49 combinações, para que nenhuma transição nova passe despercebida. */
    static Stream<Arguments> allPairs() {
        return Arrays.stream(values()).flatMap(from -> Arrays.stream(values())
                .map(to -> Arguments.of(from, to, EXPECTED.get(from).contains(to))));
    }

    @ParameterizedTest(name = "{0} -> {1}: {2}")
    @MethodSource("allPairs")
    void allowsOnlyTheExpectedTransitions(PaymentStatus from, PaymentStatus to, boolean allowed) {
        assertThat(from.canTransitionTo(to)).isEqualTo(allowed);
    }
}
