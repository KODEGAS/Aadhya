package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
class ClinicalKafkaConsumer {
    private final ObjectMapper json;
    private final OperationsService operations;

    ClinicalKafkaConsumer(ObjectMapper json, OperationsService operations) {
        this.json = json;
        this.operations = operations;
    }

    @KafkaListener(topics = "${adhya.events-topic}", groupId = "${spring.kafka.consumer.group-id}")
    void consume(String raw) {
        try {
            JsonNode event = json.readTree(raw);
            operations.acceptEvent(event);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid clinical event.", ex);
        }
    }
}
