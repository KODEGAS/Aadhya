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
    private final com.fasterxml.jackson.databind.ObjectMapper json;

    OperationsService(JdbcTemplate db, CareOpsFhirAdapter fhir, com.fasterxml.jackson.databind.ObjectMapper json) {
        this.db = db;
        this.fhir = fhir;
        this.json = json;
    }

    @Transactional
    Map<String, Object> createAppointment(ObjectNode input, CareOpsActorContext.Actor actor, String requestId) {
        requireActor(actor);
        String patient = required(input, "fhirPatientId");
        if (!actor.provider() && !actor.midwife()) throw forbidden();
        requireRequestId(requestId);
        requireScope(patient, actor);
        String starts = required(input, "startsAt");
        String ends = required(input, "endsAt");
        OffsetDateTime start = offset(starts);
        OffsetDateTime end = offset(ends);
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
            : db.queryForList("SELECT * FROM appointment_workflow WHERE fhir_patient_id IN (?,?) ORDER BY starts_at DESC LIMIT 200", actor.patientId(), "mother-" + actor.patientId());
        return rows.stream().map(this::present).toList();
    }

    @Transactional
    Map<String, Object> transitionAppointment(String id, String status, ObjectNode changes, CareOpsActorContext.Actor actor, String requestId, java.util.function.Consumer<String> recordVisit) {
        requireActor(actor);
        requireRequestId(requestId);
        if (!actor.provider() && !actor.midwife()) throw forbidden();
        if (!Set.of("CANCELLED", "COMPLETED", "NO_SHOW", "RESCHEDULE").contains(status))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported appointment transition.");
        Map<String, Object> current = one("SELECT * FROM appointment_workflow WHERE id=? FOR UPDATE", id);
        if (current == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found.");
        authorizePatientOrClinic(actor, column(current, "fhir_patient_id"), column(current, "clinic"));
        boolean reschedule = "RESCHEDULE".equals(status);
        OffsetDateTime start = reschedule ? offset(required(changes, "startsAt")) : null;
        OffsetDateTime end = reschedule ? offset(required(changes, "endsAt")) : null;
        if (reschedule && !end.isAfter(start)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Appointment end must be after start.");
        String hash = hash(actor.id(), id, status, start == null ? null : start.toString(), end == null ? null : end.toString());
        Map<String, Object> command = one("SELECT * FROM ops_command WHERE request_id=?", requestId);
        if (command != null) {
            if (!hash.equals(column(command, "command_hash"))) throw conflict();
            return present(current);
        }
        if (status.equals(column(current, "status"))) return present(current);
        if (!"BOOKED".equals(column(current, "status"))) throw conflict();
        String fhirId = column(current, "fhir_appointment_id");
        ObjectNode resource = fhir.read("Appointment", fhirId);
        if (resource == null) resource = fhir.appointment(fhirId, column(current, "fhir_patient_id"),
            column(current, "clinic"), column(current, "starts_at"), column(current, "ends_at"),
            column(current, "reason"), fhirStatus(status));
        if (reschedule) {
            resource.put("start", start.toInstant().toString()).put("end", end.toInstant().toString());
        } else {
            resource.put("status", fhirStatus(status));
        }
        fhir.commitRevision(requestId, actor.id(), column(current, "clinic"), hash, "Appointment status " + status, resource);
        if ("COMPLETED".equals(status)) recordVisit.accept(fhirId);
        if (reschedule) db.update("UPDATE appointment_workflow SET starts_at=?,ends_at=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", start, end, id);
        else db.update("UPDATE appointment_workflow SET status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", status, id);
        rememberCommand(requestId, hash, "Appointment", fhirId);
        audit(actor, "APPOINTMENT_" + status, "Appointment/" + fhirId);
        return present(appointment(id));
    }

    @Transactional
    Map<String, Object> createCollection(ObjectNode input, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        String patient = required(input, "fhirPatientId");
        requireScope(patient, actor);
        String requestId = required(input, "idempotencyKey");
        requireRequestId(requestId);
        String request = required(input, "medicationRequestFhirId");
        fhir.requirePrescription(request, patient);
        String slotStart = required(input, "slotStart");
        String slotEnd = required(input, "slotEnd");
        OffsetDateTime start = offset(slotStart);
        OffsetDateTime end = offset(slotEnd);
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
        if (!actor.provider() && !actor.midwife()) throw forbidden();
        if (requestId != null && !requestId.isBlank()) requireRequestId(requestId);
        Map<String, Object> row = one("SELECT * FROM medication_collection WHERE id=? FOR UPDATE", id);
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
        String patient = column(row, "fhir_patient_id");
        String prescriptionId = column(row, "medication_request_fhir_id");
        var prescription = fhir.requirePrescription(prescriptionId, patient);
        if (fhir.read("MedicationDispense", dispenseId) == null)
            fhir.commit(commandId, actor.id(), column(row, "clinic"), hash,
                fhir.dispense(dispenseId, patient, prescriptionId, handedOver, prescription));
        db.update("UPDATE medication_collection SET status='COLLECTED',medication_dispense_fhir_id=?,updated_at=CURRENT_TIMESTAMP WHERE id=?", dispenseId, id);
        if (command == null) rememberCommand(commandId, hash, "MedicationDispense", dispenseId);
        audit(actor, "MEDICATION_COLLECTION", "MedicationDispense/" + dispenseId);
        return present(one("SELECT * FROM medication_collection WHERE id=?", id));
    }

    List<Map<String, Object>> collections(CareOpsActorContext.Actor actor) {
        requireActor(actor);
        List<Map<String, Object>> rows = actor.admin() || actor.provider() || actor.midwife()
            ? db.queryForList("SELECT * FROM medication_collection WHERE clinic=? ORDER BY slot_start DESC LIMIT 200", actor.clinic())
            : db.queryForList("SELECT * FROM medication_collection WHERE fhir_patient_id IN (?,?) ORDER BY slot_start DESC LIMIT 200", actor.patientId(), "mother-" + actor.patientId());
        return rows.stream().map(this::present).toList();
    }

    @Transactional
    Map<String, Object> createChdrTask(ObjectNode input, CareOpsActorContext.Actor actor) {
        requireActor(actor);
        String child = required(input, "childFhirId");
        if (!actor.midwife() && !actor.provider()) throw forbidden();
        requireScope(child, actor);
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO operational_chdr_task(id,child_fhir_id,source_fhir_resource_id,assigned_to_user_id,created_by_user_id,status,due_at) VALUES(?,?,?,?,?,?,?)",
            id, child, nullable(input, "sourceFhirResourceId"), nullable(input, "assignedToUserId"), actor.id(), "OPEN",
            input.hasNonNull("dueAt") ? OffsetDateTime.parse(input.path("dueAt").asText()) : null);
        audit(actor, "CHDR_TASK_CREATE", "ChdrTask/" + id);
        return db.queryForMap("SELECT * FROM operational_chdr_task WHERE id=?", id);
    }

    com.fasterxml.jackson.databind.node.ArrayNode appointmentReminders(CareOpsActorContext.Actor actor) {
        var results = json.createArrayNode();
        if (!actor.midwife() && !actor.provider() && !actor.mother()) return results;
        var zone = java.time.ZoneId.of("Asia/Colombo");
        var today = java.time.LocalDate.now(zone);
        for (var appointment : appointments(actor)) {
            String status = column(appointment, "status");
            if (!Set.of("BOOKED", "NO_SHOW").contains(status)) continue;
            var date = offset(column(appointment, "starts_at").replace(' ', 'T')).atZoneSameInstant(zone).toLocalDate();
            if (date.isAfter(today.plusDays(7))) continue;
            String id = column(appointment, "id");
            boolean missed = "NO_SHOW".equals(status);
            var reminder = results.addObject().put("key", "appointment-" + id + "-" + date).put("childId", "")
                .put("appointmentId", id).put("childName", "Clinic appointment").put("date", date.toString())
                .put("type", missed ? "APPOINTMENT_MISSED" : "APPOINTMENT_DUE")
                .put("detail", missed ? "Missed appointment follow-up" : "Appointment follow-up")
                .put("severity", missed || date.isBefore(today) ? "WARNING" : "INFO");
            reminder.putArray("recipients").add("MOTHER").add("PHM");
        }
        return results;
    }

    @Transactional
    Map<String, Object> reminders(CareOpsActorContext.Actor actor, JsonNode clinical) {
        var combined = appointmentReminders(actor);
        clinical.forEach(combined::add);
        var acknowledgements = new LinkedHashMap<String, String>();
        for (JsonNode reminder : combined) {
            String key = reminder.path("key").asText();
            String scope = reminder.path("childId").asText("");
            if (scope.isBlank()) scope = reminder.path("appointmentId").asText();
            db.update("""
                INSERT INTO reminder_delivery(scope_id,reminder_key,actor_id) VALUES(?,?,?) ON CONFLICT DO NOTHING
                """, scope, key, actor.id());
            Map<String, Object> ack = one("SELECT acknowledged_at FROM reminder_ack WHERE child_id=? AND reminder_key=?", scope, key);
            if (ack != null) acknowledgements.put(key, column(ack, "acknowledged_at"));
        }
        return Map.of("reminders", combined, "acks", acknowledgements);
    }

    @Transactional
    void acknowledgeReminder(String id, String scopeField, String key, CareOpsActorContext.Actor actor, JsonNode available) {
        requireActor(actor);
        if (!actor.midwife()) throw forbidden();
        for (JsonNode reminder : available) {
            if (!key.equals(reminder.path("key").asText()) || !id.equals(reminder.path(scopeField).asText())) continue;
            int inserted = db.update("""
                INSERT INTO reminder_ack(child_id,reminder_key,actor_id) VALUES(?,?,?) ON CONFLICT DO NOTHING
                """, id, key, actor.id());
            if (inserted == 1) audit(actor, "ACKNOWLEDGE", "Reminder/" + id);
            return;
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The reminder was not found.");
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

    List<Map<String, Object>> alerts(CareOpsActorContext.Actor actor, int limit, int offset) {
        requireActor(actor);
        if (limit < 1 || limit > 500 || offset < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid alert page.");
        if (!actor.mother() && !actor.provider() && !actor.midwife()) return List.of();
        String sql = """
            SELECT a.id,a.patient_id,a.severity,a.title,a.detail,a.occurred_at,a.acknowledged_at,a.acknowledged_by
            FROM operational_alert a LEFT JOIN operational_patient p ON p.patient_id=a.patient_id
            WHERE a.patient_id IN (?,?) OR p.clinic=? ORDER BY a.occurred_at DESC, a.id DESC LIMIT ? OFFSET ?
            """;
        return db.queryForList(sql, actor.mother() ? actor.patientId() : "", actor.mother() ? "mother-" + actor.patientId() : "",
            actor.provider() || actor.midwife() ? actor.clinic() : "", limit, offset)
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
        boolean patientAllowed = actor.mother() && isOwnPatient(actor, alert.patientId());
        boolean clinicAllowed = (actor.provider() || actor.midwife()) && actor.clinic().equals(alert.clinic());
        if (!patientAllowed && !clinicAllowed)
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
            if (!"command_hash".equalsIgnoreCase(key)) copy.put(key.toLowerCase(java.util.Locale.ROOT),
                value instanceof java.sql.Timestamp timestamp ? timestamp.toInstant().toString() : value);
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

    private void requireScope(String patient, CareOpsActorContext.Actor actor) {
        if (actor.mother() && !isOwnPatient(actor, patient)) throw forbidden();
        authorizePatientOrClinic(actor, patient, fhir.clinic(fhir.requirePatient(patient)));
    }

    private static boolean isOwnPatient(CareOpsActorContext.Actor actor, String patient) {
        return actor.patientId() != null && (actor.patientId().equals(patient) || ("mother-" + actor.patientId()).equals(patient));
    }

    private static OffsetDateTime offset(String value) {
        try { return OffsetDateTime.parse(value); }
        catch (java.time.format.DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Send a date and time with an offset.");
        }
    }

    List<Map<String, Object>> auditLog(CareOpsActorContext.Actor actor) {
        requireActor(actor);
        if (!actor.admin()) throw forbidden();
        return db.queryForList("SELECT id,occurred_at AS at,actor_id AS actor,actor_role AS role,action,resource,outcome FROM operations_audit ORDER BY occurred_at DESC LIMIT 500")
            .stream().map(this::present).toList();
    }

    private void authorizePatientOrClinic(CareOpsActorContext.Actor actor, String patient, String clinic) {
        if (actor.admin()) return;
        if (actor.mother() && isOwnPatient(actor, patient)) return;
        if ((actor.provider() || actor.midwife()) && actor.clinic().equals(clinic)) return;
        throw forbidden();
    }

    private static ResponseStatusException forbidden() { return new ResponseStatusException(HttpStatus.FORBIDDEN, "The requested patient or clinic is not in scope."); }

    private static ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT, "This Idempotency-Key was already used for a different command."); }

    private static String required(ObjectNode input, String field) {
        String value = input == null ? "" : input.path(field).asText("").strip();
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
