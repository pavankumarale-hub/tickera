package com.pavankumar.tickera.payment;

import com.pavankumar.tickera.payment.aggregate.PaymentAggregate;
import com.pavankumar.tickera.payment.coreapi.commands.ProcessPaymentCommand;
import com.pavankumar.tickera.payment.coreapi.events.PaymentEvents.PaymentDeclinedEvent;
import com.pavankumar.tickera.payment.coreapi.events.PaymentEvents.PaymentProcessedEvent;
import org.axonframework.test.aggregate.AggregateTestFixture;
import org.axonframework.test.aggregate.FixtureConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static com.pavankumar.tickera.payment.aggregate.PaymentAggregate.DECLINE_REASON_LIMIT;
import static com.pavankumar.tickera.payment.aggregate.PaymentAggregate.ERR_AMOUNT_NOT_POSITIVE;

/**
 * Given/when/then tests over the payment event stream — no Spring, no database,
 * no Kafka. Each test drives {@link PaymentAggregate} through the Axon fixture
 * and asserts on the events produced or the exception thrown.
 */
@Tag("unit")
class PaymentAggregateTest {

    private static final String     PAYMENT_ID         = "p-1";
    private static final String     BOOKING_ID         = "b-1";
    private static final String     CUSTOMER_ID        = "cust-1";
    private static final String     CURRENCY           = "USD";
    private static final BigDecimal AMOUNT_WITHIN_LIMIT = new BigDecimal("240.00");
    private static final BigDecimal AMOUNT_OVER_LIMIT   = new BigDecimal("5000.00");
    private static final BigDecimal AMOUNT_ZERO         = new BigDecimal("0.00");

    private FixtureConfiguration<PaymentAggregate> fixture;

    @BeforeEach
    void setUp() {
        fixture = new AggregateTestFixture<>(PaymentAggregate.class);
    }

    @Test
    void chargeWithinLimit_isProcessed() {
        fixture.givenNoPriorActivity()
                .when(new ProcessPaymentCommand(PAYMENT_ID, BOOKING_ID, CUSTOMER_ID, AMOUNT_WITHIN_LIMIT, CURRENCY))
                .expectEvents(new PaymentProcessedEvent(PAYMENT_ID, BOOKING_ID, AMOUNT_WITHIN_LIMIT, CURRENCY));
    }

    @Test
    void chargeOverLimit_isDeclined() {
        fixture.givenNoPriorActivity()
                .when(new ProcessPaymentCommand(PAYMENT_ID, BOOKING_ID, CUSTOMER_ID, AMOUNT_OVER_LIMIT, CURRENCY))
                .expectEvents(new PaymentDeclinedEvent(PAYMENT_ID, BOOKING_ID, DECLINE_REASON_LIMIT));
    }

    @Test
    void nonPositiveAmount_isRejected() {
        fixture.givenNoPriorActivity()
                .when(new ProcessPaymentCommand(PAYMENT_ID, BOOKING_ID, CUSTOMER_ID, AMOUNT_ZERO, CURRENCY))
                .expectException(IllegalArgumentException.class)
                .expectExceptionMessage(ERR_AMOUNT_NOT_POSITIVE);
    }
}
