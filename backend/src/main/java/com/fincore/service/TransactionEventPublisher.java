package com.fincore.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
public class TransactionEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(TransactionEventPublisher.class);

    private final boolean kafkaEnabled;
    private final String topic;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ApplicationEventPublisher eventPublisher;
    private final CircuitBreakerService circuitBreaker;

    public TransactionEventPublisher(
            @Value("${fincore.kafka.enabled:false}") boolean kafkaEnabled,
            @Value("${fincore.kafka.topic:fincore.transactions}") String topic,
            KafkaTemplate<String, String> kafkaTemplate,
            ApplicationEventPublisher eventPublisher,
            CircuitBreakerService circuitBreaker) {
        this.kafkaEnabled = kafkaEnabled;
        this.topic = topic;
        this.kafkaTemplate = kafkaTemplate;
        this.eventPublisher = eventPublisher;
        this.circuitBreaker = circuitBreaker;
    }

    public void publish(TransactionCompletedEvent event) {
        eventPublisher.publishEvent(event);
        if (kafkaEnabled) {
            circuitBreaker.execute("kafka-publisher", () -> {
                String payload = String.format(
                        "{\"transactionId\":\"%s\",\"reference\":\"%s\",\"amount\":%s,\"status\":\"%s\",\"at\":\"%s\"}",
                        event.transactionId(), event.referenceCode(), event.amount(), event.status(), event.occurredAt());
                kafkaTemplate.send(topic, event.transactionId().toString(), payload);
                return true;
            }, () -> {
                log.warn("Kafka circuit breaker open; event {} buffered locally", event.transactionId());
                return false;
            });
        }
    }

    public record TransactionCompletedEvent(
            UUID transactionId,
            String referenceCode,
            UUID sourceAccountId,
            UUID destinationAccountId,
            BigDecimal amount,
            String status,
            Instant occurredAt
    ) {}
}
