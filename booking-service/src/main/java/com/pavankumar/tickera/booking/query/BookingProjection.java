package com.pavankumar.tickera.booking.query;

import com.pavankumar.tickera.booking.coreapi.BookingStatus;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingCancelledEvent;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingConfirmedEvent;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingCreatedEvent;
import com.pavankumar.tickera.booking.coreapi.events.BookingEvents.BookingPaidEvent;
import com.pavankumar.tickera.booking.query.BookingQueries.FindAllBookingsQuery;
import com.pavankumar.tickera.booking.query.BookingQueries.FindBookingByIdQuery;
import com.pavankumar.tickera.booking.query.BookingQueries.FindBookingsByCustomerQuery;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.axonframework.config.ProcessingGroup;
import org.axonframework.eventhandling.EventHandler;
import org.axonframework.eventhandling.Timestamp;
import org.axonframework.queryhandling.QueryHandler;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Builds and serves the booking read model. Each {@code @EventHandler} upserts
 * the {@link BookingSummary} row and evicts the Redis cache entry so the next
 * read repopulates it.
 *
 * <p>Eviction is done explicitly through the {@link Cache} API rather than with
 * {@code @CacheEvict}: Axon invokes event handlers reflectively on the target
 * bean, which bypasses Spring's caching AOP proxy — so the annotation would
 * silently do nothing here. Calling the cache API directly is unambiguous.
 * The {@code Cache} instance is resolved once at construction time to avoid a
 * repeated map lookup on every event.
 *
 * <p>Running under a named processing group lets us reset the tracking token and
 * rebuild the whole projection from the event store.
 */
@Component
@ProcessingGroup(BookingProjection.PROCESSING_GROUP)
public class BookingProjection {

    public static final String  PROCESSING_GROUP = "booking-projection";
    public static final String  CACHE            = "bookings";
    private static final String METRIC_NAME      = "tickera.booking.transitions";
    private static final String METRIC_TAG       = "to";
    private static final String METRIC_DESC      = "Cumulative booking state-machine transitions by target status";

    private final BookingSummaryRepository repository;
    private final Cache bookingsCache;
    private final Counter createdCounter;
    private final Counter confirmedCounter;
    private final Counter paidCounter;
    private final Counter cancelledCounter;

    public BookingProjection(BookingSummaryRepository repository,
                             CacheManager cacheManager,
                             MeterRegistry registry) {
        this.repository = repository;
        this.bookingsCache = cacheManager.getCache(CACHE);
        this.createdCounter   = transitionCounter(registry, BookingStatus.CREATED.name());
        this.confirmedCounter = transitionCounter(registry, BookingStatus.CONFIRMED.name());
        this.paidCounter      = transitionCounter(registry, BookingStatus.PAID.name());
        this.cancelledCounter = transitionCounter(registry, BookingStatus.CANCELLED.name());
    }

    private static Counter transitionCounter(MeterRegistry registry, String toStatus) {
        return Counter.builder(METRIC_NAME)
                .tag(METRIC_TAG, toStatus)
                .description(METRIC_DESC)
                .register(registry);
    }

    @EventHandler
    public void on(BookingCreatedEvent event, @Timestamp Instant timestamp) {
        BookingSummary summary = new BookingSummary();
        summary.setBookingId(event.bookingId());
        summary.setCustomerId(event.customerId());
        summary.setEventName(event.eventName());
        summary.setSeats(event.seats());
        summary.setAmount(event.amount());
        summary.setCurrency(event.currency());
        summary.setStatus(BookingStatus.CREATED);
        summary.setUpdatedAt(timestamp);
        repository.save(summary);
        evict(event.bookingId());
        createdCounter.increment();
    }

    @EventHandler
    public void on(BookingConfirmedEvent event, @Timestamp Instant timestamp) {
        updateStatus(event.bookingId(), BookingStatus.CONFIRMED, timestamp);
        confirmedCounter.increment();
    }

    @EventHandler
    public void on(BookingPaidEvent event, @Timestamp Instant timestamp) {
        repository.findById(event.bookingId()).ifPresent(summary -> {
            summary.setStatus(BookingStatus.PAID);
            summary.setPaymentId(event.paymentId());
            summary.setUpdatedAt(timestamp);
            repository.save(summary);
        });
        evict(event.bookingId());
        paidCounter.increment();
    }

    @EventHandler
    public void on(BookingCancelledEvent event, @Timestamp Instant timestamp) {
        updateStatus(event.bookingId(), BookingStatus.CANCELLED, timestamp);
        cancelledCounter.increment();
    }

    private void updateStatus(String bookingId, BookingStatus status, Instant timestamp) {
        repository.findById(bookingId).ifPresent(summary -> {
            summary.setStatus(status);
            summary.setUpdatedAt(timestamp);
            repository.save(summary);
        });
        evict(bookingId);
    }

    private void evict(String bookingId) {
        if (bookingsCache != null) {
            bookingsCache.evict(bookingId);
        }
    }

    @QueryHandler
    public Optional<BookingSummary> handle(FindBookingByIdQuery query) {
        return repository.findById(query.bookingId());
    }

    @QueryHandler
    public List<BookingSummary> handle(FindAllBookingsQuery query) {
        return repository.findAll();
    }

    @QueryHandler
    public List<BookingSummary> handle(FindBookingsByCustomerQuery query) {
        return repository.findByCustomerId(query.customerId());
    }
}
