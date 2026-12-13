package com.adhya.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ClinicalEventProcessor {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final KafkaTemplate<String, String> kafka;
    private final String incidentsTopic;

    ClinicalEventProcessor(JdbcTemplate db, ObjectMapper json, KafkaTemplate<String, String> kafka,
                           @Value("${adhya.incidents-topic}") String incidentsTopic) {
        this.db = db;
        this.json = json;
        this.kafka = kafka;
        this.incidentsTopic = incidentsTopic;
    }

    @KafkaListener(topics = "${adhya.events-topic}", groupId = "${spring.kafka.consumer.group-id}")
    void consume(String raw) {
        try {
            process(json.readTree(raw));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid versioned clinical event.", ex);
        }
    }

    @Transactional
    void process(JsonNode event) {
        String eventId = event.path("eventId").asText("");
        String eventType = event.path("eventType").asText("");
        String patientId = event.path("fhirPatientId").asText("");
        if (!eventId.matches("[0-9a-fA-F-]{36}") || eventType.isBlank() || patientId.isBlank())
            throw new IllegalArgumentException("eventId, eventType, and fhirPatientId are required.");
        UUID source = UUID.fromString(eventId);
        try {
            db.update("INSERT INTO processed_event(event_id,event_type) VALUES(?,?)", source, eventType);
        } catch (DuplicateKeyException duplicate) {
            return;
        }
        JsonNode payload = event.path("payload");
        if (!"clinical.observation.recorded.v1".equals(eventType)) return;
        String flag = payload.path("flag").asText("");
        if (!("HIGH".equals(flag) || "LOW".equals(flag))) return;
        UUID incident = UUID.randomUUID();
        String title = "Clinical observation requires review";
        String detail = "A synthetic observation was flagged " + flag + ".";
        db.update("INSERT INTO derived_incident(id,source_event_id,patient_id,severity,rule_name,title,detail) VALUES(?,?,?,?,?,?,?)",
            incident, source, patientId, "WARNING", "flagged-observation-v1", title, detail);
        ObjectNode output = json.createObjectNode().put("eventId", incident.toString())
            .put("eventType", "incidents.critical.v1").put("schemaVersion", 1)
            .put("occurredAt", OffsetDateTime.now().toString()).put("fhirPatientId", patientId)
            .put("correlationId", source.toString()).put("sourceEventId", source.toString());
        output.putObject("payload").put("severity", "WARNING").put("ruleName", "flagged-observation-v1")
            .put("title", title).put("detail", detail);
        kafka.send(incidentsTopic, patientId, output.toString());
    }
}
