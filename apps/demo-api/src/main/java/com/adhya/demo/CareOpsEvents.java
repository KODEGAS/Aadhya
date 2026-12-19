package com.adhya.demo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.FixedBackOff;

@Component
@Profile("!clinical")
class CareOpsEvents {
    private final CareOperations operations;
    private final ObjectMapper json;

    CareOpsEvents(CareOperations operations, ObjectMapper json) {
        this.operations = operations;
        this.json = json;
    }

    @Bean static DefaultErrorHandler careOpsKafkaErrors(KafkaTemplate<String,String> kafka) {
        return new DefaultErrorHandler(new DeadLetterPublishingRecoverer(kafka), new FixedBackOff(1500, 3));
    }

    @KafkaListener(topics = "${adhya.events-topic}")
    void consume(String payload) throws JsonProcessingException {
        operations.project(json.readTree(payload));
    }
}
