package com.pavankumar.tickera.booking;

import com.pavankumar.tickera.booking.api.BookingController;
import com.pavankumar.tickera.booking.api.dto.BookingResponse;
import com.pavankumar.tickera.booking.api.dto.CreateBookingRequest;
import com.pavankumar.tickera.booking.coreapi.BookingStatus;
import com.pavankumar.tickera.common.events.KafkaTopics;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * End-to-end slice on real infrastructure: a Postgres event store and a Kafka
 * broker, both in throwaway containers. Proves the full write path
 * (command → event → projection) <em>and</em> that confirming a booking actually
 * publishes the integration event other services depend on. This is the test
 * that would run in CI to catch wiring regressions a unit test can't.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cache.type=simple",          // no Redis needed for this slice
                "spring.data.redis.repositories.enabled=false",
                "spring.flyway.enabled=true"         // Flyway creates schema against Testcontainers DB
        })
class BookingFlowIntegrationTest {

    private static final Duration AWAIT_TIMEOUT  = Duration.ofSeconds(10);
    private static final Duration POLL_TIMEOUT   = Duration.ofMillis(500);
    private static final String   CONSUMER_GROUP = "integration-test";
    private static final String   OFFSET_RESET   = "earliest";
    private static final String   DB_NAME        = "booking_db";
    private static final String   POSTGRES_IMAGE = "postgres:16-alpine";
    private static final String   KAFKA_IMAGE    = "confluentinc/cp-kafka:7.5.1";

    private static final String     CUSTOMER_ID = "cust-42";
    private static final String     EVENT_NAME  = "Symphony Gala";
    private static final int        SEATS       = 3;
    private static final BigDecimal AMOUNT      = new BigDecimal("240.00");
    private static final String     CURRENCY    = "USD";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(POSTGRES_IMAGE)
                    .withDatabaseName(DB_NAME);

    @Container
    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse(KAFKA_IMAGE));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    private TestRestTemplate rest;

    @Test
    void confirmingABooking_updatesReadModel_andPublishesIntegrationEvent() {
        CreateBookingRequest request =
                new CreateBookingRequest(CUSTOMER_ID, EVENT_NAME, SEATS, AMOUNT, CURRENCY);

        BookingResponse created = rest.postForObject(BookingController.BASE_PATH, request, BookingResponse.class);
        assertThat(created).isNotNull();
        assertThat(created.status()).isEqualTo(BookingStatus.CREATED);
        String id = created.bookingId();

        try (KafkaConsumer<String, String> consumer = bookingEventsConsumer()) {
            rest.postForObject(BookingController.BASE_PATH + BookingController.CONFIRM_PATH, null, BookingResponse.class, id);

            // read model catches up (projection is eventually consistent)
            await().atMost(AWAIT_TIMEOUT).untilAsserted(() -> {
                BookingResponse fetched =
                        rest.getForObject(BookingController.BASE_PATH + BookingController.BY_ID_PATH, BookingResponse.class, id);
                assertThat(fetched.status()).isEqualTo(BookingStatus.CONFIRMED);
            });

            // integration event reached Kafka
            await().atMost(AWAIT_TIMEOUT).untilAsserted(() -> {
                ConsumerRecords<String, String> records = consumer.poll(POLL_TIMEOUT);
                assertThat(records).extracting(ConsumerRecord::key).contains(id);
            });
        }
    }

    private KafkaConsumer<String, String> bookingEventsConsumer() {
        Properties props = new Properties();
        props.putAll(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,  KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG,           CONSUMER_GROUP,
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,  OFFSET_RESET,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,   StringDeserializer.class.getName(),
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName()));
        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props);
        consumer.subscribe(List.of(KafkaTopics.BOOKING_EVENTS));
        return consumer;
    }
}
