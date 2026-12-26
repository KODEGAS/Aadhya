package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.DemoConfig.Store;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@Profile("!care-operations")
class ClinicalRecords implements ClinicalSource {
    static final Actor SYSTEM = new Actor("demo-seed", "Demo seed", "SYSTEM", "", null);
    private final Store clinical;
    private final FhirAdapter fhir;
    private final ObjectMapper json;

    ClinicalRecords(@Qualifier("clinicalStore") Store clinical, FhirAdapter fhir, ObjectMapper json) {
        this.clinical = clinical;
        this.fhir = fhir;
        this.json = json;
    }

    record Record(String kind, String id, String mother, String child, ObjectNode data, int version) {}
    private record Command(UUID id, Record entry, ArrayNode resources, String actor, String actorId,
                           String role, String action, String hash, boolean event, String state, int attempts) {}

    List<Record> listVisible(String kind, Actor actor) {
        if (kind.equals("clinics")) {
            return clinical.db().sql("""
                SELECT * FROM record_projection WHERE kind='clinics' AND (? OR payload->>'name'=?)
                ORDER BY payload->>'name' LIMIT 500
                """).params(actor.admin(), actor.clinic()).query(this::readRecord).list();
        }
        if (actor.mother()) {
            return clinical.db().sql("""
                SELECT * FROM record_projection WHERE kind=? AND patient_id=?
                ORDER BY recorded_at DESC, id LIMIT 500
                """).params(kind, actor.patientId()).query(this::readRecord).list();
        }
        if (!actor.provider() && !actor.midwife()) return List.of();
        return clinical.db().sql("""
            SELECT r.* FROM record_projection r
            LEFT JOIN record_projection m ON m.kind='mothers' AND m.id=r.patient_id
            LEFT JOIN record_projection c ON c.kind='children' AND c.id=r.child_id AND c.patient_id=''
            WHERE r.kind=? AND (m.payload->>'clinic'=? OR c.payload->>'clinic'=?)
            ORDER BY r.recorded_at DESC, r.id LIMIT 500
            """).params(kind, actor.clinic(), actor.clinic()).query(this::readRecord).list();
    }

    public Record find(String kind, String id) {
        return clinical.db().sql("SELECT * FROM record_projection WHERE kind = ? AND id = ?")
            .params(kind, id).query(this::readRecord).optional().orElse(null);
    }

    List<Record> childEntries(String kind, String childId) {
        return clinical.db().sql("SELECT * FROM record_projection WHERE kind=? AND child_id=? ORDER BY recorded_at,id")
            .params(kind,childId).query(this::readRecord).list();
    }

    List<Record> childEntries(String kind, List<String> children) {
        if (children.isEmpty()) return List.of();
        return clinical.db().sql("""
            SELECT * FROM record_projection WHERE kind=:kind AND child_id IN (:children)
            ORDER BY recorded_at,id
            """).param("kind",kind).param("children",children).query(this::readRecord).list();
    }

    Record findByValue(String kind, String field, String value) {
        return clinical.db().sql("""
            SELECT * FROM record_projection WHERE kind=? AND payload->>? = ?
            """).params(kind, field, value).query(this::readRecord).optional().orElse(null);
    }

    public Record require(String kind, String id) {
        Record record = find(kind, id);
        if (record == null) throw ApiProblem.absent();
        return record;
    }

    public boolean canRead(Actor actor, String motherId) {
        if (actor.mother()) return Objects.equals(actor.patientId(), motherId);
        if (!actor.provider() && !actor.midwife()) return false;
        Record mother = find("mothers", motherId);
        return mother != null && Objects.equals(actor.clinic(), mother.data().path("clinic").asText());
    }

    public void access(Actor actor, Record record, String action, String requestId) {
        if (!canRead(actor, record)) {
            audit(actor, action, record.kind() + "/" + record.id(), "DENIED", requestId);
            throw ApiProblem.forbidden();
        }
    }

    boolean canRead(Actor actor, Record record) {
        if (canRead(actor, record.mother())) return true;
        if (record.child() == null || (!actor.provider() && !actor.midwife())) return false;
        Record child = record.kind().equals("children") ? record : find("children", record.child());
        return child != null && child.mother().isEmpty() && actor.clinic().equals(child.data().path("clinic").asText());
    }

    synchronized Record save(UUID commandId, Record entry, Actor actor, String action,
                             ObjectNode submitted, boolean announce) {
        String signature = hash(actor.id() + "|" + action + "|" + entry.kind() + "|" + entry.id()
            + "|" + submitted.toString());
        Command command = command(commandId);
        if (command != null) {
            if (!command.hash().equals(signature)) throw ApiProblem.conflict("This request ID was already used.");
            if ("APPLIED".equals(command.state())) return command.entry();
            if ("FAILED".equals(command.state())) throw ApiProblem.unavailable("FHIR command needs review.");
            return apply(command);
        }
        validateUniqueness(entry);
        ArrayNode resources = fhir.map(entry.kind(), entry.id(), entry.mother(), entry.child(), entry.data());
        if (!resources.isEmpty()) resources.add(FhirAdapter.provenance(commandId, actor, action,
            submitted.path("correctionReason").asText(submitted.path("reason").asText("")), resources));
        resources.forEach(resource -> FhirAdapter.tagCommand((ObjectNode) resource, commandId));
        clinical.tx().executeWithoutResult(status -> {
            Record current = find(entry.kind(), entry.id());
            int version = current == null ? 0 : current.version();
            if (version + 1 != entry.version())
                throw ApiProblem.conflict("This record changed. Reload before editing.");
            clinical.db().sql("""
                INSERT INTO fhir_command(id,kind,record_id,patient_id,child_id,payload,resources,
                    version,actor,actor_id,actor_role,action,request_hash,event_enabled)
                VALUES(?,?,?,?,?,?::jsonb,?::jsonb,?,?,?,?,?,?,?)
                """).params(commandId, entry.kind(), entry.id(), entry.mother(), entry.child(),
                    entry.data().toString(), resources.toString(), entry.version(), actor.name(),
                    actor.id(), actor.role(), action, signature, announce).update();
        });
        return apply(Objects.requireNonNull(command(commandId)));
    }

    private void validateUniqueness(Record entry) {
        String field = switch (entry.kind()) {
            case "children" -> "regNo";
            case "mothers" -> "opd";
            case "clinics" -> "name";
            case "growth" -> "date";
            case "vaccines" -> "code";
            case "visits" -> "n";
            default -> null;
        };
        if (field == null) return;
        String value = entry.data().path(field).asText();
        if (value.isBlank()) return;
        Integer count = clinical.db().sql("""
            SELECT count(*) FROM record_projection WHERE kind = ? AND id <> ?
              AND child_id IS NOT DISTINCT FROM ? AND lower(payload->>?) = lower(?)
            """).params(entry.kind(), entry.id(), entry.kind().equals("children") ? null : entry.child(), field, value)
            .query(Integer.class).single();
        if (entry.kind().equals("children"))
            count = clinical.db().sql("""
                SELECT count(*) FROM record_projection WHERE kind='children' AND id <> ? AND lower(payload->>'regNo')=lower(?)
                """).params(entry.id(), value).query(Integer.class).single();
        if (count > 0) throw ApiProblem.conflict("A matching record already exists.");
    }

    private Record apply(Command command) {
        Record entry = command.entry();
        try {
            if (command.attempts() == 0 || !fhir.confirmed(command.resources(), command.id().toString()))
                fhir.write(command.resources());
        } catch (ApiProblem problem) {
            boolean invalidResource = problem.status == org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY;
            clinical.db().sql("""
                UPDATE fhir_command SET attempts=attempts+1, retry_at=now() + interval '10 seconds',
                    state=CASE WHEN ? OR attempts >= 5 THEN 'FAILED' ELSE 'PENDING' END WHERE id=?
                """).params(invalidResource, command.id()).update();
            throw problem;
        }
        clinical.tx().executeWithoutResult(status -> {
            clinical.db().sql("""
                INSERT INTO record_projection(kind,id,patient_id,child_id,payload,version)
                VALUES(?,?,?,?,?::jsonb,?)
                ON CONFLICT (kind,id) DO UPDATE SET payload=excluded.payload, version=excluded.version
                """).params(entry.kind(), entry.id(), entry.mother(), entry.child(), entry.data().toString(),
                    entry.version()).update();
            var actor = new Actor(command.actorId(), command.actor(), command.role(), "", null);
            if (command.event()) {
                String subjectId = entry.mother().isBlank() && entry.child() != null
                    ? "child-" + entry.child() : "mother-" + entry.mother();
                var event = instance.objectNode().put("eventId", command.id().toString()).put("schemaVersion", 1)
                    .put("eventType", eventName(entry.kind())).put("occurredAt", OffsetDateTime.now().toString())
                    .put("fhirPatientId", subjectId).put("recordType", entry.kind())
                    .put("correlationId", command.id().toString())
                    .put("recordId", entry.id()).put("action", command.action());
                if (entry.child() != null) event.put("fhirChildId", "child-" + entry.child());
                clinical.db().sql("INSERT INTO event_outbox(id,partition_key,payload) VALUES(?,?,?::jsonb)")
                    .params(command.id(), subjectId, event.toString()).update();
                audit(actor, command.action(), entry.kind() + "/" + entry.id(), "SUCCESS", command.id().toString());
            }
            clinical.db().sql("UPDATE fhir_command SET state='APPLIED' WHERE id=?").param(command.id()).update();
        });
        return entry;
    }

    @Scheduled(fixedDelay = 10000)
    synchronized void reconcile() {
        var pending = clinical.db().sql("""
            SELECT id FROM fhir_command WHERE state='PENDING' AND retry_at <= now() ORDER BY occurred_at LIMIT 8
            """).query(UUID.class).list();
        for (UUID id : pending) {
            try { apply(Objects.requireNonNull(command(id))); }
            catch (RuntimeException exception) {
                LoggerFactory.getLogger(getClass()).warn("FHIR command {} remains unconfirmed", id);
            }
        }
    }

    void audit(Actor actor, String action, String resource, String outcome, String requestId) {
        clinical.tx().executeWithoutResult(status -> {
            UUID id = UUID.randomUUID();
            clinical.db().sql("""
                INSERT INTO clinical_audit(id,actor_id,actor,role,action,resource,outcome,request_id)
                VALUES(?,?,?,?,?,?,?,?)
                """).params(id, actor.id(), actor.name(), actor.role(), action, resource, outcome, requestId).update();
            FhirAuditDelivery.enqueue(clinical, id, "clinical", actor, action, resource, outcome, requestId);
        });
    }

    List<Map<String, Object>> auditLog() {
        return clinical.db().sql("SELECT * FROM clinical_audit ORDER BY occurred_at DESC LIMIT 200")
            .query((rs, row) -> auditRow(rs)).list();
    }

    static Map<String,Object> auditRow(ResultSet rs) throws SQLException {
        return Map.of("id", rs.getString("id"), "actor", rs.getString("actor"), "role", rs.getString("role"),
            "action", rs.getString("action"), "resource", rs.getString("resource"), "outcome", rs.getString("outcome"),
            "at", rs.getObject("occurred_at", OffsetDateTime.class).toString());
    }

    private Command command(UUID id) {
        return clinical.db().sql("SELECT * FROM fhir_command WHERE id=?").param(id).query((rs, row) ->
            new Command(id, new Record(rs.getString("kind"), rs.getString("record_id"), rs.getString("patient_id"),
                rs.getString("child_id"), (ObjectNode) parse(rs.getString("payload")), rs.getInt("version")),
                (ArrayNode) parse(rs.getString("resources")), rs.getString("actor"), rs.getString("actor_id"),
                rs.getString("actor_role"), rs.getString("action"), rs.getString("request_hash"),
                rs.getBoolean("event_enabled"), rs.getString("state"), rs.getInt("attempts"))).optional().orElse(null);
    }

    private Record readRecord(ResultSet rs, int row) throws SQLException {
        return new Record(rs.getString("kind"), rs.getString("id"), rs.getString("patient_id"),
            rs.getString("child_id"), (ObjectNode) parse(rs.getString("payload")), rs.getInt("version"));
    }

    JsonNode parse(String raw) {
        try { return json.readTree(raw); }
        catch (java.io.IOException ex) { throw new IllegalStateException("Invalid stored demo JSON", ex); }
    }

    static String eventName(String kind) {
        return switch (kind) {
            case "mothers", "children" -> "clinical.patient.upserted";
            case "observations" -> "clinical.observation.recorded";
            case "deliveries" -> "clinical.delivery.recorded";
            case "appointments" -> "ops.appointment.recorded";
            default -> "ops.chdr.recorded";
        };
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
