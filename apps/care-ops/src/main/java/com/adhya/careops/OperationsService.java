package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class OperationsService {
    private final JdbcTemplate db;
    private final CareOpsFhirAdapter fhir;

    OperationsService(JdbcTemplate db, CareOpsFhirAdapter fhir) { this.db = db; this.fhir = fhir; }

    @Transactional
    Map<String, Object> createAppointment(ObjectNode input, CareOpsActorContext.Actor actor, String requestId) {
        requireActor(actor);
        String patient = required(input, "fhirPatientId");
        if (actor.mother() && !patient.equals(actor.patientId())) throw forbidden();
        requireRequestId(requestId);
        fhir.requirePatient(patient);
        String starts = required(input, "startsAt");
        String ends = required(input, "endsAt");
        OffsetDateTime start = OffsetDateTime.parse(starts);
        OffsetDateTime end = OffsetDateTime.parse(ends);
        if (!end.isAfter(start)) throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Appointment end must be after start.");
        String id = UUID.randomUUID().toString();
        String fhirId = "appointment-" + id;
        String clinic = actor.clinic();
        fhir.write(fhir.appointment(fhirId, patient, clinic, starts, ends, input.path("reason").asText(null)));
        db.update("INSERT INTO appointment_workflow(id,request_id,fhir_appointment_id,fhir_patient_id,pregnancy_id,child_fhir_id,clinic,requested_by_user_id,status,starts_at,ends_at,reason) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            id, requestId, fhirId, patient, nullable(input, "pregnancyId"), nullable(input, "childFhirId"), clinic, actor.id(), "BOOKED", start, end, nullable(input, "reason"));
        audit(actor, "APPOINTMENT_CREATE", "Appointment/" + fhirId);
        return appointment(id);
    }

    List<Map<String, Object>> appointments(CareOpsActorContext.Actor actor) {
        requireActor(actor);
        if (actor.admin() || actor.provider() || actor.midwife())
            return db.queryForList("SELECT * FROM appointment_workflow WHERE clinic=? ORDER BY starts_at DESC LIMIT 200", actor.clinic());
        return db.queryForList("SELECT * FROM appointment_workflow WHERE fhir_patient_id=? ORDER BY starts_at DESC LIMIT 200", actor.patientId());
    }

    @Transactional
    Map<String, Object> transitionAppointment(String id, String status, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        Map<String, Object> current = db.queryForMap("SELECT * FROM appointment_workflow WHERE id=?", id);
        authorizePatientOrClinic(actor, String.valueOf(current.get("fhir_patient_id")), String.valueOf(current.get("clinic")));
        if (!Set.of("CANCELLED", "COMPLETED", "NO_SHOW").contains(status))
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Unsupported appointment transition.");
        db.update("UPDATE appointment_workflow SET status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", status, id);
        audit(actor, "APPOINTMENT_" + status, "Appointment/" + current.get("fhir_appointment_id"));
        return appointment(id);
    }

    @Transactional
    Map<String, Object> createCollection(ObjectNode input, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        String patient = required(input, "fhirPatientId");
        authorizePatientOrClinic(actor, patient, actor.clinic());
        fhir.requirePatient(patient);
        String requestId = required(input, "idempotencyKey");
        String request = required(input, "medicationRequestFhirId");
        OffsetDateTime start = OffsetDateTime.parse(required(input, "slotStart"));
        OffsetDateTime end = OffsetDateTime.parse(required(input, "slotEnd"));
        if (!end.isAfter(start)) throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Collection slot end must be after start.");
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO medication_collection(id,request_id,medication_request_fhir_id,fhir_patient_id,clinic,requested_by_user_id,status,slot_start,slot_end) VALUES(?,?,?,?,?,?,?,?,?)",
            id, requestId, request, patient, actor.clinic(), actor.id(), "BOOKED", start, end);
        audit(actor, "MEDICATION_COLLECTION_CREATE", "MedicationCollection/" + id);
        return db.queryForMap("SELECT * FROM medication_collection WHERE id=?", id);
    }

    @Transactional
    Map<String, Object> collect(String id, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        Map<String, Object> row = db.queryForMap("SELECT * FROM medication_collection WHERE id=?", id);
        authorizePatientOrClinic(actor, String.valueOf(row.get("fhir_patient_id")), String.valueOf(row.get("clinic")));
        String dispense = "dispense-" + id;
        fhir.write(fhir.dispense(dispense, String.valueOf(row.get("fhir_patient_id")), String.valueOf(row.get("medication_request_fhir_id"))));
        db.update("UPDATE medication_collection SET status='COLLECTED',medication_dispense_fhir_id=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", dispense, id);
        audit(actor, "MEDICATION_COLLECTION", "MedicationDispense/" + dispense);
        return db.queryForMap("SELECT * FROM medication_collection WHERE id=?", id);
    }

    List<Map<String, Object>> collections(CareOpsActorContext.Actor actor) {
        requireActor(actor);
        if (actor.admin() || actor.provider() || actor.midwife())
            return db.queryForList("SELECT * FROM medication_collection WHERE clinic=? ORDER BY slot_start DESC LIMIT 200", actor.clinic());
        return db.queryForList("SELECT * FROM medication_collection WHERE fhir_patient_id=? ORDER BY slot_start DESC LIMIT 200", actor.patientId());
    }

    @Transactional
    Map<String, Object> createChdrTask(ObjectNode input, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        String child = required(input, "childFhirId");
        if (actor.mother() && !child.equals(actor.patientId())) throw forbidden();
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO operational_chdr_task(id,child_fhir_id,source_fhir_resource_id,assigned_to_user_id,created_by_user_id,status,due_at) VALUES(?,?,?,?,?,?,?)",
            id, child, nullable(input, "sourceFhirResourceId"), nullable(input, "assignedToUserId"), actor.id(), "OPEN",
            input.hasNonNull("dueAt") ? OffsetDateTime.parse(input.path("dueAt").asText()) : null);
        audit(actor, "CHDR_TASK_CREATE", "ChdrTask/" + id);
        return db.queryForMap("SELECT * FROM operational_chdr_task WHERE id=?", id);
    }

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

    private Map<String, Object> appointment(String id) { return db.queryForMap("SELECT * FROM appointment_workflow WHERE id=?", id); }

    private void requireActor(CareOpsActorContext.Actor actor) {
        if (actor == null || actor.id() == null || actor.id().isBlank()) throw new ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "An authenticated user is required.");
    }

    private void authorizePatientOrClinic(CareOpsActorContext.Actor actor, String patient, String clinic) {
        if (actor.admin()) return;
        if (actor.mother() && patient.equals(actor.patientId())) return;
        if ((actor.provider() || actor.midwife()) && actor.clinic().equals(clinic)) return;
        throw forbidden();
    }

    private static ResponseStatusException forbidden() { return new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "The requested patient or clinic is not in scope."); }

    private static String required(ObjectNode input, String field) {
        String value = input.path(field).asText("").strip();
        if (value.isBlank()) throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, field + " is required.");
        return value;
    }

    private static String nullable(ObjectNode input, String field) {
        return input.hasNonNull(field) && !input.path(field).asText().isBlank() ? input.path(field).asText() : null;
    }

    private static void requireRequestId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._-]{1,80}"))
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
    }

    private void audit(CareOpsActorContext.Actor actor, String action, String resource) {
        db.update("INSERT INTO operations_audit(id,actor_id,actor_role,action,resource,outcome) VALUES(?,?,?,?,?,?)",
            UUID.randomUUID(), actor.id(), actor.role(), action, resource, "SUCCESS");
    }

    private record AlertScope(String patientId, String clinic) {}
}
