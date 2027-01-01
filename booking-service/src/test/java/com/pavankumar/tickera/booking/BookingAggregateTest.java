package com.pavankumar.tickera.booking;

import com.pavankumar.tickera.booking.aggregate.BookingAggregate;
import com.pavankumar.tickera.booking.coreapi.BookingStatus;
import com.pavankumar.tickera.booking.coreapi.commands.BookingCommands.CancelBookingCommand;
import com.pavankumar.tickera.booking.coreapi.commands.BookingCommands.ConfirmBookingCommand;
import com.pavankumar.tickera.booking.coreapi.commands.BookingCommands.CreateBookingCommand;
import com.pavankumar.tickera.booking.coreapi.commands.BookingCommands.MarkBookingPaidCommand;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingCancelledEvent;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingConfirmedEvent;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingCreatedEvent;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingPaidEvent;
import org.axonframework.test.aggregate.AggregateTestFixture;
import org.axonframework.test.aggregate.FixtureConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

/**
 * Given/when/then tests over the event stream — no Spring, no database, no Kafka.
 * This is the fast inner loop of TDD on an event-sourced aggregate: you assert on
 * the events produced (or the exception thrown), not on mutable getters.
 */
@Tag("unit")
class BookingAggregateTest {

    private static final String ID           = "b-1";
    private static final String CUSTOMER_ID  = "cust-1";
    private static final String EVENT_NAME   = "Jazz Night";
    private static final int    SEATS        = 2;
    private static final BigDecimal AMOUNT   = new BigDecimal("120.00");
    private static final String CURRENCY     = "USD";
    private static final String PAYMENT_ID      = "pay-9";
    private static final String CANCEL_REASON   = "payment timeout";
    private static final String REASON_CHANGED  = "changed my mind";
    private static final String REASON_DUPLICATE = "duplicate cancel";

    private FixtureConfiguration<BookingAggregate> fixture;

    @BeforeEach
    void setUp() {
        fixture = new AggregateTestFixture<>(BookingAggregate.class);
    }

    @Test
    void createBooking_emitsCreatedEvent() {
        fixture.givenNoPriorActivity()
                .when(new CreateBookingCommand(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY))
                .expectSuccessfulHandlerExecution()
                .expectEvents(new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY));
    }

    @Test
    void createBooking_rejectsNonPositiveSeats() {
        fixture.givenNoPriorActivity()
                .when(new CreateBookingCommand(ID, CUSTOMER_ID, EVENT_NAME, 0, AMOUNT, CURRENCY))
                .expectException(IllegalArgumentException.class)
                .expectExceptionMessage(BookingAggregate.ERR_SEATS_REQUIRED);
    }

    @Test
    void confirm_thenPay_walksTheHappyPath() {
        fixture.given(new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY))
                .when(new ConfirmBookingCommand(ID))
                .expectEvents(new BookingConfirmedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY));

        fixture.given(
                        new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY),
                        new BookingConfirmedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY))
                .when(new MarkBookingPaidCommand(ID, PAYMENT_ID))
                .expectEvents(new BookingPaidEvent(ID, PAYMENT_ID));
    }

    @Test
    void cannotPayABookingThatWasNeverConfirmed() {
        fixture.given(new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY))
                .when(new MarkBookingPaidCommand(ID, PAYMENT_ID))
                .expectException(IllegalStateException.class)
                .expectExceptionMessage(BookingAggregate.ERR_PAY_STATE + BookingStatus.CREATED + ")");
    }

    @Test
    void cannotCancelAPaidBooking() {
        fixture.given(
                        new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY),
                        new BookingConfirmedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY),
                        new BookingPaidEvent(ID, PAYMENT_ID))
                .when(new CancelBookingCommand(ID, REASON_CHANGED))
                .expectException(IllegalStateException.class)
                .expectExceptionMessage(BookingAggregate.ERR_CANCEL_STATE + BookingStatus.PAID);
    }

    @Test
    void confirmedBookingCanBeCancelled() {
        fixture.given(
                        new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY),
                        new BookingConfirmedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY))
                .when(new CancelBookingCommand(ID, CANCEL_REASON))
                .expectEvents(new BookingCancelledEvent(ID, CANCEL_REASON));
    }

    @Test
    void cannotConfirmAnAlreadyConfirmedBooking() {
        fixture.given(
                        new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY),
                        new BookingConfirmedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY))
                .when(new ConfirmBookingCommand(ID))
                .expectException(IllegalStateException.class)
                .expectExceptionMessage(BookingAggregate.ERR_CONFIRM_STATE + BookingStatus.CONFIRMED + ")");
    }

    @Test
    void cannotCancelAnAlreadyCancelledBooking() {
        fixture.given(
                        new BookingCreatedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY),
                        new BookingConfirmedEvent(ID, CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY),
                        new BookingCancelledEvent(ID, CANCEL_REASON))
                .when(new CancelBookingCommand(ID, REASON_DUPLICATE))
                .expectException(IllegalStateException.class)
                .expectExceptionMessage(BookingAggregate.ERR_CANCEL_STATE + BookingStatus.CANCELLED);
    }
}
