package com.pavankumar.tickera.payment.config;

import com.pavankumar.tickera.common.events.KafkaTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Explicit Kafka topic declarations and consumer error handling for payment-service.
 * See booking-service {@code KafkaConfig} for full rationale.
 */
@Configuration
public class KafkaConfig {

    private static final int    PARTITIONS         = 3;
    private static final short  REPLICAS           = 1;   // increase to 3 in a multi-broker cluster
    private static final long   BACKOFF_INITIAL_MS = 1_000L;
    private static final double BACKOFF_MULTIPLIER = 2.0;
    private static final int    RETRY_ATTEMPTS     = 3;

    @Bean
    public NewTopic bookingEventsTopic() {
        return TopicBuilder.name(KafkaTopics.BOOKING_EVENTS)
                .partitions(PARTITIONS)
                .replicas(REPLICAS)
                .build();
    }

    @Bean
    public NewTopic bookingEventsDlt() {
        return TopicBuilder.name(KafkaTopics.BOOKING_EVENTS + ".DLT")
                .partitions(PARTITIONS)
                .replicas(REPLICAS)
                .build();
    }

    @Bean
    public NewTopic paymentEventsTopic() {
        return TopicBuilder.name(KafkaTopics.PAYMENT_EVENTS)
                .partitions(PARTITIONS)
                .replicas(REPLICAS)
                .build();
    }

    @Bean
    public NewTopic paymentEventsDlt() {
        return TopicBuilder.name(KafkaTopics.PAYMENT_EVENTS + ".DLT")
                .partitions(PARTITIONS)
                .replicas(REPLICAS)
                .build();
    }

    /**
     * Applies to all {@code @KafkaListener} containers in this service.
     * Three retries with exponential backoff; exhausted records go to the DLT.
     */
    @Bean
    public CommonErrorHandler kafkaErrorHandler(KafkaOperations<?, ?> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);
        ExponentialBackOff backOff = new ExponentialBackOff(BACKOFF_INITIAL_MS, BACKOFF_MULTIPLIER);
        backOff.setMaxAttempts(RETRY_ATTEMPTS);
        return new DefaultErrorHandler(recoverer, backOff);
    }
}
