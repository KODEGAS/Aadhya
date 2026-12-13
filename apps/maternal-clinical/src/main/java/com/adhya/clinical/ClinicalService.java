package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ClinicalService {
    private final JdbcTemplate db;
    private final FhirAdapter fhir;
    private final ObjectMapper json;
    private final ClinicalActorContext actors;

    ClinicalService(JdbcTemplate db, FhirAdapter fhir, ObjectMapper json, ClinicalActorContext actors) {
        this.db = db;
        this.fhir = fhir;
        this.json = json;
        this.actors = actors;
    }

    @Transactional
    Map<String, Object> registerMother(ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.admin()) throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical provider access is required.");
        requireRequestId(requestId);
        String id = UUID.randomUUID().toString();
        String opd = required(input, "opd");
        String name = required(input, "name");
        String dob = required(input, "dob");
        if (LocalDate.parse(dob).isAfter(LocalDate.now())) throw ApiProblem.bad("Date of birth cannot be in the future.");
        ObjectNode record = input.deepCopy();
        record.put("id", id).put("clinic", actor.clinic()).put("registeredAt", LocalDate.now().toString());
        String hash = hash(requestId + record);
        if (db.queryForObject("SELECT count(*) FROM clinical_command WHERE request_id=?", Integer.class, requestId) > 0)
            throw ApiProblem.conflict("This request ID was already used.");
        ObjectNode resource = fhir.patient(id, name, dob, opd);
        fhir.write(resource);
        db.update("INSERT INTO clinical_record(kind,id,mother_id,payload,version,fhir_resource_type,fhir_resource_id,actor_user_id,actor_role,actor_clinic,subject_fhir_id,correlation_id) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            "mother", id, id, record.toString(), 1, "Patient", "mother-" + id, actor.id(), actor.role(), actor.clinic(), "mother-" + id, requestId);
        db.update("INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id) VALUES(?,?,?,?,?,?,?,?)",
            requestId, "mother", id, hash, "APPLIED", actor.id(), actor.role(), requestId);
        db.update("INSERT INTO clinical_outbox(event_id,partition_key,event_type,payload) VALUES(?,?,?,?::jsonb)",
            UUID.randomUUID(), "mother-" + id, "clinical.patient.upserted.v1",
            event("clinical.patient.upserted.v1", "mother-" + id, id, record).toString());
        return response("mother", id, record, "Patient/mother-" + id);
    }

    @Transactional(readOnly = true)
    Map<String, Object> getMother(String id, ClinicalActorContext.Actor actor) {
        Map<String, Object> mother = find("mother", id);
        authorize(actor, id, (ObjectNode) mother.get("data"));
        return mother;
    }

    @Transactional
    Map<String, Object> createPregnancy(String motherId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.admin()) throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical provider access is required.");
        requireRequestId(requestId);
        Map<String, Object> mother = getMother(motherId, actor);
        String lmp = required(input, "lmp");
        LocalDate.parse(lmp);
        String id = UUID.randomUUID().toString();
        ObjectNode record = input.deepCopy().put("id", id).put("motherId", motherId).put("status", "ACTIVE");
        ObjectNode resource = fhir.pregnancy(id, motherId, lmp);
        fhir.write(resource);
        db.update("INSERT INTO clinical_record(kind,id,mother_id,payload,version,fhir_resource_type,fhir_resource_id,actor_user_id,actor_role,actor_clinic,subject_fhir_id,correlation_id) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            "pregnancy", id, motherId, record.toString(), 1, "EpisodeOfCare", "pregnancy-" + id, actor.id(), actor.role(), actor.clinic(), "mother-" + motherId, requestId);
        db.update("INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id) VALUES(?,?,?,?,?,?,?,?)",
            requestId, "pregnancy", id, hash(requestId + record), "APPLIED", actor.id(), actor.role(), requestId);
        db.update("INSERT INTO clinical_outbox(event_id,partition_key,event_type,payload) VALUES(?,?,?,?::jsonb)",
            UUID.randomUUID(), "mother-" + motherId, "clinical.pregnancy.created.v1",
            event("clinical.pregnancy.created.v1", "mother-" + motherId, id, record).toString());
        return response("pregnancy", id, record, "EpisodeOfCare/pregnancy-" + id);
    }

    @Transactional(readOnly = true)
    Map<String, Object> getPregnancy(String id, ClinicalActorContext.Actor actor) {
        Map<String, Object> pregnancy = find("pregnancy", id);
        authorize(actor, ((ObjectNode) pregnancy.get("data")).path("motherId").asText(), null);
        return pregnancy;
    }

    @Transactional
    Map<String, Object> createObservation(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        Parent parent = parent("pregnancy", pregnancyId, actor);
        required(input, "date"); required(input, "type"); required(input, "value");
        String id = UUID.randomUUID().toString();
        ObjectNode record = input.deepCopy().put("id", id).put("pregnancyId", pregnancyId).put("recordedBy", actor.name());
        fhir.write(fhir.observation(id, parent.motherId(), pregnancyId, record));
        return persist("observation", id, parent.motherId(), record, "Observation", "observation-" + id,
            "clinical.observation.recorded.v1", requestId, actor);
    }

    @Transactional(readOnly = true)
    java.util.List<Map<String, Object>> observations(String pregnancyId, ClinicalActorContext.Actor actor) {
        Parent parent = parent("pregnancy", pregnancyId, actor);
        return list("observation", parent.motherId(), "pregnancyId", pregnancyId);
    }

    @Transactional
    Map<String, Object> createUltrasound(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        Parent parent = parent("pregnancy", pregnancyId, actor);
        required(input, "date"); required(input, "type");
        String id = UUID.randomUUID().toString();
        ObjectNode record = input.deepCopy().put("id", id).put("pregnancyId", pregnancyId).put("sonographer", actor.name());
        fhir.write(fhir.ultrasound(id, parent.motherId(), pregnancyId, record));
        return persist("ultrasound", id, parent.motherId(), record, "DiagnosticReport", "ultrasound-" + id,
            "clinical.ultrasound.recorded.v1", requestId, actor);
    }

    @Transactional(readOnly = true)
    java.util.List<Map<String, Object>> ultrasounds(String pregnancyId, ClinicalActorContext.Actor actor) {
        Parent parent = parent("pregnancy", pregnancyId, actor);
        return list("ultrasound", parent.motherId(), "pregnancyId", pregnancyId);
    }

    @Transactional
    Map<String, Object> recordDelivery(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        Parent parent = parent("pregnancy", pregnancyId, actor);
        required(input, "date");
        if (!input.path("baby").isObject()) throw ApiProblem.bad("Newborn details are required.");
        ObjectNode baby = (ObjectNode) input.path("baby");
        required(baby, "sex"); required(baby, "weightKg");
        String childId = UUID.nameUUIDFromBytes(("child:" + pregnancyId).getBytes(StandardCharsets.UTF_8)).toString();
        ObjectNode child = baby.deepCopy().put("id", childId).put("childId", childId)
            .put("motherId", parent.motherId()).put("pregnancyId", pregnancyId)
            .put("name", baby.path("name").asText("Newborn"))
            .put("dob", input.path("date").asText()).put("regNo", "DELIVERY-" + pregnancyId)
            .put("clinic", actor.clinic());
        ObjectNode delivery = input.deepCopy().put("id", pregnancyId).put("pregnancyId", pregnancyId).put("childId", childId)
            .put("attendant", actor.name());
        var resources = json.createArrayNode().add(fhir.child(childId, child))
            .add(fhir.delivery(pregnancyId, parent.motherId(), pregnancyId, delivery, childId));
        fhir.writeTransaction(resources);
        persist("child", childId, parent.motherId(), child, "Patient", "child-" + childId,
            "clinical.child.linked.v1", requestId + ".child", actor);
        Map<String, Object> saved = persist("delivery", pregnancyId, parent.motherId(), delivery, "Encounter", "delivery-" + pregnancyId,
            "clinical.delivery.recorded.v1", requestId, actor);
        db.update("UPDATE clinical_record SET payload = jsonb_set(payload, '{status}', to_jsonb(?::text), true), version = version + 1 WHERE kind='pregnancy' AND id=?",
            "DELIVERED", pregnancyId);
        return saved;
    }

    @Transactional(readOnly = true)
    Map<String, Object> getDelivery(String pregnancyId, ClinicalActorContext.Actor actor) {
        Parent parent = parent("pregnancy", pregnancyId, actor);
        return find("delivery", pregnancyId);
    }

    @Transactional(readOnly = true)
    java.util.List<Map<String, Object>> children(ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.midwife() && !actor.mother()) throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical access is required.");
        if (actor.mother()) return list("child", actor.patientId(), null, null);
        return db.query("SELECT id,payload,fhir_resource_type,fhir_resource_id,version FROM clinical_record WHERE kind='child' AND payload->>'clinic'=? ORDER BY created_at DESC",
            (org.springframework.jdbc.core.ResultSetExtractor<java.util.List<Map<String, Object>>>) this::records, actor.clinic());
    }

    @Transactional(readOnly = true)
    Map<String, Object> getChild(String id, ClinicalActorContext.Actor actor) {
        Map<String, Object> child = find("child", id);
        ObjectNode payload = (ObjectNode) child.get("data");
        authorize(actor, payload.path("motherId").asText(), payload);
        return child;
    }

    @Transactional
    Map<String, Object> createMedicationRequest(String patientId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        requireRequestId(requestId);
        Map<String, Object> childOrMother = findBySubject(patientId);
        authorize(actor, String.valueOf(childOrMother.get("motherId")), (ObjectNode) childOrMother.get("data"));
        required(input, "medication");
        required(input, "dosage");
        String id = UUID.randomUUID().toString();
        String fhirId = "medication-request-" + id;
        fhir.write(fhir.medicationRequest(id, patientId, actor.id(), input));
        fhir.write(fhir.provenance(id, patientId, actor.id(), "MedicationRequest", fhirId));
        db.update("INSERT INTO clinical_medication_request(id,fhir_resource_id,subject_fhir_id,pregnancy_id,actor_user_id,actor_role,status,payload) VALUES(?,?,?,?,?,?,?,?::jsonb)",
            id, fhirId, patientId, nullable(input, "pregnancyId"), actor.id(), actor.role(), "ACTIVE", input.deepCopy().put("id", id).toString());
        db.update("INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id) VALUES(?,?,?,?,?,?,?,?)",
            requestId, "medication-request", id, hash(requestId + input), "APPLIED", actor.id(), actor.role(), requestId);
        return Map.of("kind", "MedicationRequest", "id", id, "fhirReference", "MedicationRequest/" + fhirId, "data", input);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> medicationRequests(String patientId, ClinicalActorContext.Actor actor) {
        Map<String, Object> subject = findBySubject(patientId);
        authorize(actor, String.valueOf(subject.get("motherId")), (ObjectNode) subject.get("data"));
        return db.queryForList("SELECT id,fhir_resource_id,subject_fhir_id,pregnancy_id,actor_user_id,status,payload,created_at FROM clinical_medication_request WHERE subject_fhir_id=? ORDER BY created_at DESC", patientId);
    }

    @Transactional
    Map<String, Object> createChdrRecord(String childId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        requireRequestId(requestId);
        Map<String, Object> child = find("child", childId);
        authorize(actor, String.valueOf(((ObjectNode) child.get("data")).path("motherId").asText()), (ObjectNode) child.get("data"));
        String patientId = "child-" + childId;
        String type = required(input, "type");
        String id = UUID.randomUUID().toString();
        ObjectNode resource;
        String fhirType;
        if ("questionnaire".equals(type)) {
            resource = fhir.questionnaireResponse(id, patientId, actor.id(), input);
            fhirType = "QuestionnaireResponse";
        } else if ("immunization".equals(type)) {
            resource = fhir.immunization(id, patientId, actor.id(), input);
            fhirType = "Immunization";
        } else {
            required(input, "date");
            resource = fhir.childObservation(id, patientId, actor.id(), input);
            fhirType = "Observation";
        }
        fhir.write(resource);
        fhir.write(fhir.provenance(id, patientId, actor.id(), fhirType, resource.path("id").asText()));
        db.update("INSERT INTO clinical_chdr_record(id,fhir_resource_type,fhir_resource_id,subject_fhir_id,actor_user_id,actor_role,encounter_fhir_id,payload) VALUES(?,?,?,?,?,?,?,?::jsonb)",
            id, fhirType, resource.path("id").asText(), patientId, actor.id(), actor.role(), nullable(input, "encounterFhirId"), input.deepCopy().put("id", id).toString());
        db.update("INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id) VALUES(?,?,?,?,?,?,?,?)",
            requestId, "chdr-" + fhirType, id, hash(requestId + input), "APPLIED", actor.id(), actor.role(), requestId);
        return Map.of("kind", fhirType, "id", id, "fhirReference", fhirType + "/" + resource.path("id").asText(), "data", input);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> chdr(String childId, ClinicalActorContext.Actor actor) {
        Map<String, Object> child = find("child", childId);
        authorize(actor, String.valueOf(((ObjectNode) child.get("data")).path("motherId").asText()), (ObjectNode) child.get("data"));
        return db.queryForList("SELECT id,fhir_resource_type,fhir_resource_id,subject_fhir_id,actor_user_id,actor_role,encounter_fhir_id,payload,created_at FROM clinical_chdr_record WHERE subject_fhir_id=? ORDER BY created_at DESC", "child-" + childId);
    }

    private Map<String, Object> findBySubject(String patientId) {
        String localId = patientId.replaceFirst("^(mother|child)-", "");
        String kind = patientId.startsWith("child-") ? "child" : "mother";
        return find(kind, localId);
    }

    private static String nullable(ObjectNode input, String field) {
        return input.hasNonNull(field) && !input.path(field).asText().isBlank() ? input.path(field).asText() : null;
    }

    private Map<String, Object> persist(String kind, String id, String motherId, ObjectNode record,
                                        String fhirType, String fhirId, String eventType, String requestId,
                                        ClinicalActorContext.Actor actor) {
        requireRequestId(requestId);
        if (db.queryForObject("SELECT count(*) FROM clinical_command WHERE request_id=?", Integer.class, requestId) > 0)
            throw ApiProblem.conflict("This request ID was already used.");
        String subject = "child".equals(kind) ? "child-" + id : "mother-" + motherId;
        db.update("INSERT INTO clinical_record(kind,id,mother_id,payload,version,fhir_resource_type,fhir_resource_id,actor_user_id,actor_role,actor_clinic,subject_fhir_id,correlation_id) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            kind, id, motherId, record.toString(), 1, fhirType, fhirId, actor.id(), actor.role(), actor.clinic(), subject, requestId);
        db.update("INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id) VALUES(?,?,?,?,?,?,?,?)",
            requestId, kind, id, hash(requestId + record), "APPLIED", actor.id(), actor.role(), requestId);
        db.update("INSERT INTO clinical_outbox(event_id,partition_key,event_type,payload) VALUES(?,?,?,?::jsonb)",
            UUID.randomUUID(), "mother-" + motherId, eventType,
            event(eventType, "mother-" + motherId, id, record).toString());
        return response(kind, id, record, fhirType + "/" + fhirId);
    }

    private Parent parent(String kind, String id, ClinicalActorContext.Actor actor) {
        try {
            return db.query("SELECT mother_id,payload FROM clinical_record WHERE kind=? AND id=?",
                (org.springframework.jdbc.core.ResultSetExtractor<Parent>) rs -> {
                if (!rs.next()) throw ApiProblem.absent();
                String motherId = rs.getString("mother_id");
                try { authorize(actor, motherId, (ObjectNode) json.readTree(rs.getString("payload"))); }
                catch (java.io.IOException ex) { throw new IllegalStateException("Stored clinical record is invalid", ex); }
                return new Parent(motherId);
                }, kind, id);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) { throw ApiProblem.absent(); }
    }

    private java.util.List<Map<String, Object>> list(String kind, String motherId, String field, String value) {
        String sql = "SELECT id,payload,fhir_resource_type,fhir_resource_id,version FROM clinical_record WHERE kind=? AND mother_id=?";
        Object[] params = new Object[]{kind, motherId};
        if (field != null) { sql += " AND payload->>? = ?"; params = new Object[]{kind, motherId, field, value}; }
        sql += " ORDER BY created_at DESC";
        return db.query(sql, (org.springframework.jdbc.core.ResultSetExtractor<java.util.List<Map<String, Object>>>) this::records, params);
    }

    private java.util.List<Map<String, Object>> records(java.sql.ResultSet rs) throws java.sql.SQLException {
        var result = new java.util.ArrayList<Map<String, Object>>();
        while (rs.next()) {
            try { result.add(response(rs.getString("fhir_resource_type"), rs.getString("id"), (ObjectNode) json.readTree(rs.getString("payload")), rs.getString("fhir_resource_type") + "/" + rs.getString("fhir_resource_id"))); }
            catch (java.io.IOException ex) { throw new IllegalStateException("Stored clinical record is invalid", ex); }
        }
        return result;
    }

    private void requireProvider(ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.admin()) throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical provider access is required.");
    }

    private void authorize(ClinicalActorContext.Actor actor, String motherId, ObjectNode payload) {
        if (actor.admin()) return;
        if (actor.mother() && actor.patientId().equals(motherId)) return;
        if ((actor.provider() || actor.midwife()) && payload != null && !payload.path("clinic").asText().isBlank()
                && actor.clinic().equals(payload.path("clinic").asText())) return;
        if ((actor.provider() || actor.midwife()) && (payload == null || payload.path("clinic").asText().isBlank())) {
            String clinic = db.queryForObject("SELECT payload->>'clinic' FROM clinical_record WHERE kind='mother' AND id=?", String.class, motherId);
            if (actor.clinic().equals(clinic)) return;
        }
        throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical record access is not authorized.");
    }

    private record Parent(String motherId) {}

    private Map<String, Object> find(String kind, String id) {
        return db.query("SELECT id,payload,fhir_resource_type,fhir_resource_id,version FROM clinical_record WHERE kind=? AND id=?",
            rs -> {
                if (!rs.next()) throw ApiProblem.absent();
                try {
                    JsonNode payload = json.readTree(rs.getString("payload"));
                    return response(kind, id, (ObjectNode) payload,
                        rs.getString("fhir_resource_type") + "/" + rs.getString("fhir_resource_id"));
                } catch (Exception ex) { throw new IllegalStateException("Stored clinical record is invalid", ex); }
            }, kind, id);
    }

    private static Map<String, Object> response(String kind, String id, ObjectNode payload, String fhir) {
        return Map.of("kind", kind, "id", id, "version", 1, "fhirReference", fhir, "data", payload);
    }

    private static String required(ObjectNode input, String field) {
        String value = input.path(field).asText("").strip();
        if (value.isBlank()) throw ApiProblem.bad(field + " is required.");
        return value;
    }

    private static void requireRequestId(String requestId) {
        if (requestId == null || !requestId.matches("[A-Za-z0-9._-]{1,80}"))
            throw ApiProblem.bad("A valid Idempotency-Key is required.");
    }

    private static ObjectNode event(String type, String patient, String recordId, ObjectNode payload) {
        var event = payload.objectNode();
        event.put("eventId", UUID.randomUUID().toString()).put("eventType", type)
            .put("schemaVersion", 1).put("occurredAt", java.time.OffsetDateTime.now().toString())
            .put("fhirPatientId", patient).put("recordId", recordId).set("payload", payload);
        return event;
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
