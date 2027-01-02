package com.pavankumar.tickera.notification;

import com.pavankumar.tickera.common.events.BookingConfirmedIntegrationEvent;
import com.pavankumar.tickera.common.events.PaymentCompletedIntegrationEvent;
import com.pavankumar.tickera.common.events.PaymentFailedIntegrationEvent;
import com.pavankumar.tickera.notification.domain.Notification;
import com.pavankumar.tickera.notification.domain.NotificationRepository;
import com.pavankumar.tickera.notification.listener.NotificationListener;

import static com.pavankumar.tickera.notification.listener.NotificationListener.EMAIL;
import static com.pavankumar.tickera.notification.listener.NotificationListener.SMS;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link NotificationListener}. Drives each {@code @KafkaHandler}
 * directly — no Spring context, no embedded broker — and asserts that the correct
 * {@link com.pavankumar.tickera.notification.domain.Notification} is persisted for
 * each integration event type.
 */
@Tag("unit")
class NotificationListenerTest {

    private static final String     BOOKING_ID     = "book-1";
    private static final String     EVENT_ID       = "evt-0";
    private static final String     PAYMENT_ID     = "pay-1";
    private static final String     CUSTOMER_ID    = "cust-1";
    private static final String     CURRENCY       = "USD";
    private static final String     EVENT_NAME     = "Jazz Night";
    private static final String     DECLINE_REASON = "Card declined";
    private static final int        SEATS          = 2;
    private static final BigDecimal BOOKING_AMOUNT = new BigDecimal("120.00");
    private static final BigDecimal PAYMENT_AMOUNT = new BigDecimal("240.00");

    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final NotificationListener listener = new NotificationListener(repository);

    @Test
    void bookingConfirmed_persistsAnEmailNotification() {
        listener.on(new BookingConfirmedIntegrationEvent(
                EVENT_ID, BOOKING_ID, CUSTOMER_ID, EVENT_NAME, SEATS, BOOKING_AMOUNT, CURRENCY));

        Notification saved = captureNotification();
        assertThat(saved.getBookingId()).isEqualTo(BOOKING_ID);
        assertThat(saved.getChannel()).isEqualTo(EMAIL);
        assertThat(saved.getMessage()).contains(EVENT_NAME).contains(String.valueOf(SEATS));
    }

    @Test
    void paymentCompleted_persistsAnEmailNotification() {
        listener.on(new PaymentCompletedIntegrationEvent(
                EVENT_ID, PAYMENT_ID, BOOKING_ID, PAYMENT_AMOUNT, CURRENCY));

        Notification saved = captureNotification();
        assertThat(saved.getBookingId()).isEqualTo(BOOKING_ID);
        assertThat(saved.getChannel()).isEqualTo(EMAIL);
        assertThat(saved.getMessage()).contains(PAYMENT_AMOUNT.toPlainString());
    }

    @Test
    void paymentFailed_persistsAnSmsNotification() {
        listener.on(new PaymentFailedIntegrationEvent(
                EVENT_ID, PAYMENT_ID, BOOKING_ID, DECLINE_REASON));

        Notification saved = captureNotification();
        assertThat(saved.getBookingId()).isEqualTo(BOOKING_ID);
        assertThat(saved.getChannel()).isEqualTo(SMS);
        assertThat(saved.getMessage()).contains(DECLINE_REASON);
    }

    private Notification captureNotification() {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }
}
