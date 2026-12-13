package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ClinicalService {
    private final JdbcTemplate db;
    private final FhirAdapter fhir;
    private final ObjectMapper json;

    ClinicalService(JdbcTemplate db, FhirAdapter fhir, ObjectMapper json) {
        this.db = db;
        this.fhir = fhir;
        this.json = json;
    }

    @Transactional
    Map<String, Object> registerMother(ObjectNode input, String requestId) {
        requireRequestId(requestId);
        String id = UUID.randomUUID().toString();
        String opd = required(input, "opd");
        String name = required(input, "name");
        String dob = required(input, "dob");
        if (LocalDate.parse(dob).isAfter(LocalDate.now())) throw ApiProblem.bad("Date of birth cannot be in the future.");
        ObjectNode record = input.deepCopy();
        record.put("id", id).put("registeredAt", LocalDate.now().toString());
        String hash = hash(requestId + record);
        if (db.queryForObject("SELECT count(*) FROM clinical_command WHERE request_id=?", Integer.class, requestId) > 0)
            throw ApiProblem.conflict("This request ID was already used.");
        ObjectNode resource = fhir.patient(id, name, dob, opd);
        fhir.write(resource);
        db.update("INSERT INTO clinical_record(kind,id,mother_id,payload,version,fhir_resource_type,fhir_resource_id) VALUES(?,?,?,?,?,?,?)",
            "mother", id, id, record.toString(), 1, "Patient", "mother-" + id);
        db.update("INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state) VALUES(?,?,?,?,?)",
            requestId, "mother", id, hash, "APPLIED");
        db.update("INSERT INTO clinical_outbox(event_id,partition_key,event_type,payload) VALUES(?,?,?,?::jsonb)",
            UUID.randomUUID(), "mother-" + id, "clinical.patient.upserted.v1",
            event("clinical.patient.upserted.v1", "mother-" + id, id, record).toString());
        return response("mother", id, record, "Patient/mother-" + id);
    }

    @Transactional(readOnly = true)
    Map<String, Object> getMother(String id) {
        return find("mother", id);
    }

    @Transactional
    Map<String, Object> createPregnancy(String motherId, ObjectNode input, String requestId) {
        requireRequestId(requestId);
        find("mother", motherId);
        String lmp = required(input, "lmp");
        LocalDate.parse(lmp);
        String id = UUID.randomUUID().toString();
        ObjectNode record = input.deepCopy().put("id", id).put("motherId", motherId).put("status", "ACTIVE");
        ObjectNode resource = fhir.pregnancy(id, motherId, lmp);
        fhir.write(resource);
        db.update("INSERT INTO clinical_record(kind,id,mother_id,payload,version,fhir_resource_type,fhir_resource_id) VALUES(?,?,?,?,?,?,?)",
            "pregnancy", id, motherId, record.toString(), 1, "EpisodeOfCare", "pregnancy-" + id);
        db.update("INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state) VALUES(?,?,?,?,?)",
            requestId, "pregnancy", id, hash(requestId + record), "APPLIED");
        db.update("INSERT INTO clinical_outbox(event_id,partition_key,event_type,payload) VALUES(?,?,?,?::jsonb)",
            UUID.randomUUID(), "mother-" + motherId, "clinical.pregnancy.created.v1",
            event("clinical.pregnancy.created.v1", "mother-" + motherId, id, record).toString());
        return response("pregnancy", id, record, "EpisodeOfCare/pregnancy-" + id);
    }

    @Transactional(readOnly = true)
    Map<String, Object> getPregnancy(String id) { return find("pregnancy", id); }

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
