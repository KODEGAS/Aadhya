package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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
        if ("clinical.patient.upserted.v1".equals(type)) {
            JsonNode payload = event.path("payload");
            db.update("""
                INSERT INTO operational_patient(patient_id,clinic,name)
                VALUES(?,?,?)
                ON CONFLICT (patient_id) DO UPDATE SET clinic=excluded.clinic,name=excluded.name,updated_at=CURRENT_TIMESTAMP
                """, patient, payload.path("clinic").asText(null), payload.path("name").asText(null));
        }
    }

    List<Map<String, Object>> alerts(CareOpsActorContext.Actor actor) {
        String sql = """
            SELECT a.id,a.patient_id,a.severity,a.title,a.detail,a.occurred_at,a.acknowledged_at,a.acknowledged_by
            FROM operational_alert a LEFT JOIN operational_patient p ON p.patient_id=a.patient_id
            WHERE ? OR a.patient_id=? OR p.clinic=? ORDER BY a.occurred_at DESC LIMIT 500
            """;
        return db.queryForList(sql, actor.admin(), actor.mother() ? actor.patientId() : "", actor.clinic())
            .stream().map(row -> Map.of(
                "id", row.get("id"), "patientId", row.get("patient_id"), "severity", row.get("severity"),
                "title", row.get("title"), "detail", row.get("detail"), "date", row.get("occurred_at"),
                "acknowledged", row.get("acknowledged_at") != null,
                "acknowledgedBy", row.get("acknowledged_by") == null ? "" : row.get("acknowledged_by"))).toList();
    }

    @Transactional
    void acknowledge(String id, CareOpsActorContext.Actor actor) {
        AlertScope alert = db.query("SELECT a.patient_id,p.clinic FROM operational_alert a LEFT JOIN operational_patient p ON p.patient_id=a.patient_id WHERE a.id=?",
            rs -> {
                if (!rs.next()) throw new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Alert not found.");
                return new AlertScope(rs.getString("patient_id"), rs.getString("clinic"));
            }, id);
        boolean patientAllowed = actor.mother() && actor.patientId().equals(alert.patientId());
        boolean clinicAllowed = (actor.provider() || actor.midwife()) && actor.clinic().equals(alert.clinic());
        if (!actor.admin() && !patientAllowed && !clinicAllowed)
                throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "Alert access is not authorized.");
        db.update("UPDATE operational_alert SET acknowledged_at=COALESCE(acknowledged_at,CURRENT_TIMESTAMP), acknowledged_by=COALESCE(acknowledged_by,?) WHERE id=?",
            actor.id(), id);
        db.update("INSERT INTO operations_audit(id,actor_id,actor_role,action,resource,outcome) VALUES(?,?,?,?,?,?)",
            UUID.randomUUID(), actor.id(), actor.role(), "ACKNOWLEDGE", "Alert/" + id, "SUCCESS");
    }

    private static OffsetDateTime parseTime(String value) {
        return value == null ? OffsetDateTime.now() : OffsetDateTime.parse(value);
    }

    private record AlertScope(String patientId, String clinic) {}
}
