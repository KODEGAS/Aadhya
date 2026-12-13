package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OperationsService {
    private final JdbcTemplate db;

    OperationsService(JdbcTemplate db) { this.db = db; }

    @Transactional
    void acceptEvent(JsonNode event) {
        String idText = event.path("eventId").asText("");
        String type = event.path("eventType").asText("");
        String patient = event.path("fhirPatientId").asText("");
        if (!idText.matches("[0-9a-fA-F-]{36}") || type.isBlank() || patient.isBlank())
            throw new IllegalArgumentException("eventId, eventType, and fhirPatientId are required.");
        UUID id = UUID.fromString(idText);
        try {
            db.update("INSERT INTO processed_event(event_id,event_type) VALUES(?,?)", id, type);
        } catch (DuplicateKeyException duplicate) {
            return;
        }
        if ("incidents.critical.v1".equals(type) || "clinical.observation.recorded.v1".equals(type)) {
            JsonNode payload = event.path("payload");
            String severity = payload.path("severity").asText("INFO");
            if (!severity.matches("INFO|WARNING|CRITICAL")) severity = "INFO";
            db.update("INSERT INTO operational_alert(id,patient_id,severity,title,detail,source_event_id,occurred_at) VALUES(?,?,?,?,?,?,?)",
                "event-" + id, patient, severity, payload.path("title").asText("Clinical review signal"),
                payload.path("detail").asText("A clinical event requires review."), id,
                parseTime(event.path("occurredAt").asText(null)));
        }
    }

    private static OffsetDateTime parseTime(String value) {
        return value == null ? OffsetDateTime.now() : OffsetDateTime.parse(value);
    }
}
