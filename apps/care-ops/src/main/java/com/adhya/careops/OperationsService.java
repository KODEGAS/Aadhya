package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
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
        if (!end.isAfter(start)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Appointment end must be after start.");
        String reason = nullable(input, "reason");
        String hash = hash(patient, starts, ends, reason, nullable(input, "pregnancyId"), nullable(input, "childFhirId"), actor.clinic());
        Map<String, Object> existing = one("SELECT * FROM appointment_workflow WHERE request_id=?", requestId);
        if (existing != null) {
            if (!hash.equals(column(existing, "command_hash"))) throw conflict();
            return present(existing);
        }
        String id = stableId("appointment", requestId);
        String fhirId = "appointment-" + id;
        guard("Appointment", fhirId, hash);
        fhir.commit(requestId, actor.id(), actor.clinic(), hash,
            fhir.appointment(fhirId, patient, actor.clinic(), starts, ends, reason, "booked"));
        try {
            db.update("INSERT INTO appointment_workflow(id,request_id,fhir_appointment_id,fhir_patient_id,pregnancy_id,child_fhir_id,clinic,requested_by_user_id,status,starts_at,ends_at,reason,command_hash) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, requestId, fhirId, patient, nullable(input, "pregnancyId"), nullable(input, "childFhirId"), actor.clinic(), actor.id(), "BOOKED", start, end, reason, hash);
        } catch (DuplicateKeyException duplicate) {
            Map<String, Object> raced = one("SELECT * FROM appointment_workflow WHERE request_id=?", requestId);
            if (raced != null && hash.equals(column(raced, "command_hash"))) return present(raced);
            throw conflict();
        }
        audit(actor, "APPOINTMENT_CREATE", "Appointment/" + fhirId);
        return present(appointment(id));
    }

    List<Map<String, Object>> appointments(CareOpsActorContext.Actor actor) {
        requireActor(actor);
        List<Map<String, Object>> rows = actor.admin() || actor.provider() || actor.midwife()
            ? db.queryForList("SELECT * FROM appointment_workflow WHERE clinic=? ORDER BY starts_at DESC LIMIT 200", actor.clinic())
            : db.queryForList("SELECT * FROM appointment_workflow WHERE fhir_patient_id=? ORDER BY starts_at DESC LIMIT 200", actor.patientId());
        return rows.stream().map(this::present).toList();
    }

    @Transactional
    Map<String, Object> transitionAppointment(String id, String status, CareOpsActorContext.Actor actor, String requestId) {
        requireActor(actor);
        requireRequestId(requestId);
        if (!Set.of("CANCELLED", "COMPLETED", "NO_SHOW").contains(status))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported appointment transition.");
        Map<String, Object> current = appointment(id);
        authorizePatientOrClinic(actor, column(current, "fhir_patient_id"), column(current, "clinic"));
        String hash = hash(id, status);
        Map<String, Object> command = one("SELECT * FROM ops_command WHERE request_id=?", requestId);
        if (command != null) {
            if (!hash.equals(column(command, "command_hash"))) throw conflict();
            return present(current);
        }
        if (status.equals(column(current, "status"))) return present(current);
        String fhirId = column(current, "fhir_appointment_id");
        ObjectNode resource = fhir.read("Appointment", fhirId);
        if (resource == null) resource = fhir.appointment(fhirId, column(current, "fhir_patient_id"),
            column(current, "clinic"), column(current, "starts_at"), column(current, "ends_at"),
            column(current, "reason"), fhirStatus(status));
        resource.put("status", fhirStatus(status));
        fhir.commitRevision(requestId, actor.id(), column(current, "clinic"), hash, "Appointment status " + status, resource);
        db.update("UPDATE appointment_workflow SET status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", status, id);
        rememberCommand(requestId, hash, "Appointment", fhirId);
        audit(actor, "APPOINTMENT_" + status, "Appointment/" + fhirId);
        return present(appointment(id));
    }

    @Transactional
    Map<String, Object> createCollection(ObjectNode input, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        String patient = required(input, "fhirPatientId");
        authorizePatientOrClinic(actor, patient, actor.clinic());
        fhir.requirePatient(patient);
        String requestId = required(input, "idempotencyKey");
        requireRequestId(requestId);
        String request = required(input, "medicationRequestFhirId");
        String slotStart = required(input, "slotStart");
        String slotEnd = required(input, "slotEnd");
        OffsetDateTime start = OffsetDateTime.parse(slotStart);
        OffsetDateTime end = OffsetDateTime.parse(slotEnd);
        if (!end.isAfter(start)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Collection slot end must be after start.");
        String hash = hash(patient, request, slotStart, slotEnd, actor.clinic());
        Map<String, Object> existing = one("SELECT * FROM medication_collection WHERE request_id=?", requestId);
        if (existing != null) {
            if (!hash.equals(column(existing, "command_hash"))) throw conflict();
            return present(existing);
        }
        String id = stableId("collection", requestId);
        try {
            db.update("INSERT INTO medication_collection(id,request_id,medication_request_fhir_id,fhir_patient_id,clinic,requested_by_user_id,status,slot_start,slot_end,command_hash) VALUES(?,?,?,?,?,?,?,?,?,?)",
                id, requestId, request, patient, actor.clinic(), actor.id(), "BOOKED", start, end, hash);
        } catch (DuplicateKeyException duplicate) {
            Map<String, Object> raced = one("SELECT * FROM medication_collection WHERE request_id=?", requestId);
            if (raced != null && hash.equals(column(raced, "command_hash"))) return present(raced);
            throw conflict();
        }
        audit(actor, "MEDICATION_COLLECTION_CREATE", "MedicationCollection/" + id);
        return present(one("SELECT * FROM medication_collection WHERE id=?", id));
    }

    @Transactional
    Map<String, Object> collect(String id, CareOpsActorContext.Actor actor, String requestId) {
        requireActor(actor);
        if (requestId != null && !requestId.isBlank()) requireRequestId(requestId);
        Map<String, Object> row = one("SELECT * FROM medication_collection WHERE id=?", id);
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medication collection not found.");
        authorizePatientOrClinic(actor, column(row, "fhir_patient_id"), column(row, "clinic"));
        if ("COLLECTED".equals(column(row, "status")) && column(row, "medication_dispense_fhir_id") != null)
            return present(row);
        String commandId = requestId == null || requestId.isBlank() ? "collect-" + id : requestId;
        String hash = hash(id, "COLLECTED");
        Map<String, Object> command = one("SELECT * FROM ops_command WHERE request_id=?", commandId);
        if (command != null && !hash.equals(column(command, "command_hash"))) throw conflict();
        String dispenseId = "dispense-" + id;
        String handedOver = OffsetDateTime.now().toString();
        fhir.commit(commandId, actor.id(), column(row, "clinic"), hash,
            fhir.dispense(dispenseId, column(row, "fhir_patient_id"), column(row, "medication_request_fhir_id"), handedOver));
        db.update("UPDATE medication_collection SET status='COLLECTED',medication_dispense_fhir_id=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", dispenseId, id);
        if (command == null) rememberCommand(commandId, hash, "MedicationDispense", dispenseId);
        audit(actor, "MEDICATION_COLLECTION", "MedicationDispense/" + dispenseId);
        return present(one("SELECT * FROM medication_collection WHERE id=?", id));
    }

    List<Map<String, Object>> collections(CareOpsActorContext.Actor actor) {
        requireActor(actor);
        List<Map<String, Object>> rows = actor.admin() || actor.provider() || actor.midwife()
            ? db.queryForList("SELECT * FROM medication_collection WHERE clinic=? ORDER BY slot_start DESC LIMIT 200", actor.clinic())
            : db.queryForList("SELECT * FROM medication_collection WHERE fhir_patient_id=? ORDER BY slot_start DESC LIMIT 200", actor.patientId());
        return rows.stream().map(this::present).toList();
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
    void acknowledgeReminder(String childId, String key, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        if (!actor.midwife() && !actor.provider() && !actor.admin()) throw forbidden();
        if (childId == null || childId.isBlank() || key == null || key.length() > 200 || !key.matches("[A-Za-z0-9_.:\\-]+") || !key.contains(childId))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid reminder key.");
        Integer existing = db.queryForObject("SELECT count(*) FROM reminder_ack WHERE child_id=? AND reminder_key=?", Integer.class, childId, key);
        if (existing != null && existing > 0) return;
        db.update("INSERT INTO reminder_ack(child_id,reminder_key,actor_id) VALUES(?,?,?)", childId, key, actor.id());
        audit(actor, "ACKNOWLEDGE", "Reminder/" + childId);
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
                if (!rs.next()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Alert not found.");
                return new AlertScope(rs.getString("patient_id"), rs.getString("clinic"));
            }, id);
        boolean patientAllowed = actor.mother() && actor.patientId().equals(alert.patientId());
        boolean clinicAllowed = (actor.provider() || actor.midwife()) && actor.clinic().equals(alert.clinic());
        if (!actor.admin() && !patientAllowed && !clinicAllowed)
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Alert access is not authorized.");
        db.update("UPDATE operational_alert SET acknowledged_at=COALESCE(acknowledged_at,CURRENT_TIMESTAMP), acknowledged_by=COALESCE(acknowledged_by,?) WHERE id=?",
            actor.id(), id);
        db.update("INSERT INTO operations_audit(id,actor_id,actor_role,action,resource,outcome) VALUES(?,?,?,?,?,?)",
            UUID.randomUUID(), actor.id(), actor.role(), "ACKNOWLEDGE", "Alert/" + id, "SUCCESS");
    }

    private static OffsetDateTime parseTime(String value) {
        return value == null ? OffsetDateTime.now() : OffsetDateTime.parse(value);
    }

    private Map<String, Object> appointment(String id) {
        Map<String, Object> row = one("SELECT * FROM appointment_workflow WHERE id=?", id);
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found.");
        return row;
    }

    private Map<String, Object> one(String sql, Object... args) {
        List<Map<String, Object>> rows = db.queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void rememberCommand(String requestId, String hash, String type, String resourceId) {
        try {
            db.update("INSERT INTO ops_command(request_id,command_hash,resource_type,resource_id) VALUES(?,?,?,?)",
                requestId, hash, type, resourceId);
        } catch (DuplicateKeyException duplicate) {
            Map<String, Object> raced = one("SELECT * FROM ops_command WHERE request_id=?", requestId);
            if (raced != null && hash.equals(column(raced, "command_hash"))) return;
            throw conflict();
        }
    }

    private static String column(Map<String, Object> row, String name) {
        if (row == null || name == null) return null;
        if (row.containsKey(name)) return row.get(name) == null ? null : String.valueOf(row.get(name));
        String upper = name.toUpperCase(java.util.Locale.ROOT);
        if (row.containsKey(upper)) return row.get(upper) == null ? null : String.valueOf(row.get(upper));
        return null;
    }

    private Map<String, Object> present(Map<String, Object> row) {
        var copy = new LinkedHashMap<String, Object>();
        row.forEach((key, value) -> {
            if (!"command_hash".equalsIgnoreCase(key)) copy.put(key.toLowerCase(java.util.Locale.ROOT), value);
        });
        return copy;
    }

    private void guard(String type, String id, String hash) {
        var existing = fhir.read(type, id);
        if (existing != null && !hash.equals(fhir.commandHash(existing))) throw conflict();
    }

    private static String fhirStatus(String status) {
        return switch (status) {
            case "CANCELLED" -> "cancelled";
            case "COMPLETED" -> "fulfilled";
            case "NO_SHOW" -> "noshow";
            default -> "booked";
        };
    }

    private static String stableId(String scope, String requestId) {
        return UUID.nameUUIDFromBytes((scope + ":" + requestId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String hash(String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String joined = String.join("\u001f", java.util.Arrays.stream(parts).map(part -> part == null ? "" : part).toList());
            return HexFormat.of().formatHex(digest.digest(joined.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void requireActor(CareOpsActorContext.Actor actor) {
        if (actor == null || actor.id() == null || actor.id().isBlank()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "An authenticated user is required.");
    }

    private void authorizePatientOrClinic(CareOpsActorContext.Actor actor, String patient, String clinic) {
        if (actor.admin()) return;
        if (actor.mother() && patient.equals(actor.patientId())) return;
        if ((actor.provider() || actor.midwife()) && actor.clinic().equals(clinic)) return;
        throw forbidden();
    }

    private static ResponseStatusException forbidden() { return new ResponseStatusException(HttpStatus.FORBIDDEN, "The requested patient or clinic is not in scope."); }

    private static ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT, "This Idempotency-Key was already used for a different command."); }

    private static String required(ObjectNode input, String field) {
        String value = input.path(field).asText("").strip();
        if (value.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " is required.");
        return value;
    }

    private static String nullable(ObjectNode input, String field) {
        return input.hasNonNull(field) && !input.path(field).asText().isBlank() ? input.path(field).asText() : null;
    }

    private static void requireRequestId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._-]{1,80}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Idempotency-Key is required.");
    }

    private void audit(CareOpsActorContext.Actor actor, String action, String resource) {
        db.update("INSERT INTO operations_audit(id,actor_id,actor_role,action,resource,outcome) VALUES(?,?,?,?,?,?)",
            UUID.randomUUID(), actor.id(), actor.role(), action, resource, "SUCCESS");
    }

    private record AlertScope(String patientId, String clinic) {}
}
