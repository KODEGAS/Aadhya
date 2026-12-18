package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
class ClinicalOutboxPublisher {
    private final JdbcTemplate db;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;
    private final int maxAttempts;

    ClinicalOutboxPublisher(JdbcTemplate db, KafkaTemplate<String, String> kafka, ObjectMapper json,
                            @Value("${adhya.events-topic}") String topic,
                            @Value("${adhya.outbox.max-attempts:10}") int maxAttempts) {
        this.db = db;
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${adhya.outbox.poll-delay:15000}")
    void publishPending() {
        List<OutboxRow> rows = db.query("""
            SELECT event_id, partition_key, event_type, payload, attempts
            FROM clinical_outbox
            WHERE published_at IS NULL AND dead_lettered_at IS NULL AND next_attempt_at <= CURRENT_TIMESTAMP
            ORDER BY created_at LIMIT 50
            """, (rs, row) -> new OutboxRow(UUID.fromString(rs.getString("event_id")),
                rs.getString("partition_key"), rs.getString("event_type"), rs.getString("payload"), rs.getInt("attempts")));
        rows.forEach(this::publish);
    }

    private void publish(OutboxRow row) {
        try {
            JsonNode payload = json.readTree(row.payload());
            kafka.send(topic, row.partitionKey(), payload.toString()).whenComplete((result, error) -> {
                if (error == null) markPublished(row.id());
                else markFailure(row, error.getMessage());
            });
        } catch (Exception error) {
            markFailure(row, error.getMessage());
        }
    }

    private void markPublished(UUID id) {
        db.update("UPDATE clinical_outbox SET published_at=CURRENT_TIMESTAMP WHERE event_id=? AND published_at IS NULL", id);
    }

    private void markFailure(OutboxRow row, String message) {
        int attempts = row.attempts() + 1;
        if (attempts >= maxAttempts) {
            db.update("UPDATE clinical_outbox SET attempts=?, dead_lettered_at=CURRENT_TIMESTAMP, last_error=? WHERE event_id=?",
                attempts, truncate(message), row.id());
            return;
        }
        db.update("UPDATE clinical_outbox SET attempts=?, next_attempt_at=CURRENT_TIMESTAMP + (? * INTERVAL '15 seconds'), last_error=? WHERE event_id=?",
            attempts, attempts, truncate(message), row.id());
    }

    private static String truncate(String message) {
        if (message == null) return "Kafka publish failed.";
        return message.length() > 600 ? message.substring(0, 600) : message;
    }

    private record OutboxRow(UUID id, String partitionKey, String eventType, String payload, int attempts) {}
}
