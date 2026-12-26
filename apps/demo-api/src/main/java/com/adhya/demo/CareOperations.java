package com.adhya.demo;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.DemoConfig.Store;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!clinical")
class CareOperations implements Operations {
    private final Store ops;
    private final ClinicalSource records;

    CareOperations(@Qualifier("opsStore") Store ops, ClinicalSource records) {
        this.ops = ops;
        this.records = records;
    }

    public void seedAlert(JsonNode item) {
        ops.db().sql("""
            INSERT INTO alert(id,patient_id,severity,title,detail,date,acknowledged_at)
            VALUES (?,?,?,?,?, ?, CASE WHEN ? THEN now() ELSE NULL END)
            ON CONFLICT DO NOTHING
            """).params(item.path("id").asText(), item.path("patientId").asText(),
            item.path("severity").asText(), item.path("title").asText(), item.path("detail").asText(),
            Date.valueOf(item.path("date").asText()), item.path("acknowledged").asBoolean()).update();
    }

    public List<Map<String, Object>> alerts(Actor actor) {
        return ops.db().sql("SELECT * FROM alert ORDER BY date DESC,id LIMIT 300").query((rs, row) -> {
            String patient = rs.getString("patient_id");
            if (!records.canRead(actor, patient)) return null;
            var mother = records.find("mothers", patient);
            return Map.<String, Object>of("id", rs.getString("id"), "patientId", patient,
                "patientName", mother == null ? "Patient" : mother.data().path("name").asText(),
                "severity", rs.getString("severity"), "title", rs.getString("title"), "detail", rs.getString("detail"),
                "date", rs.getDate("date").toLocalDate().toString(), "acknowledged", rs.getObject("acknowledged_at") != null);
        }).list().stream().filter(java.util.Objects::nonNull).toList();
    }

    public void acknowledgeAlert(String id, Actor actor, String requestId) {
        if (!actor.provider()) throw ApiProblem.forbidden();
        String patient = ops.db().sql("SELECT patient_id FROM alert WHERE id=?")
            .param(id).query(String.class).optional().orElseThrow(ApiProblem::absent);
        check(actor, patient, "Alert/" + id, requestId);
        ops.tx().executeWithoutResult(status -> {
            int changed = ops.db().sql("""
                UPDATE alert SET acknowledged_at=now(),acknowledged_by=? WHERE id=? AND acknowledged_at IS NULL
                """).params(actor.id(),id).update();
            if (changed > 0) audit(actor, "ACKNOWLEDGE", "Alert/" + id, "SUCCESS", requestId);
        });
    }

    public void acknowledgeReminder(String key, ClinicalRecords.Record child, Actor actor, String requestId) {
        if (!actor.midwife()) throw ApiProblem.forbidden();
        records.access(actor, child, "ACKNOWLEDGE", requestId);
        if (key.length() > 200 || !key.matches("[A-Za-z0-9_.:\\-]+"))
            throw ApiProblem.bad("Invalid reminder key.");
        ops.tx().executeWithoutResult(status -> {
            int changed = ops.db().sql("""
                INSERT INTO reminder_ack(child_id,reminder_key,actor_id) VALUES (?,?,?) ON CONFLICT DO NOTHING
                """).params(child.id(), key, actor.id()).update();
            if (changed > 0) audit(actor, "ACKNOWLEDGE", "Reminder/" + child.id(), "SUCCESS", requestId);
        });
    }

    public void deliverReminders(List<CareCalendar.Reminder> reminders, Actor actor) {
        String audience = actor.mother() ? "MOTHER" : "CARE_TEAM";
        ops.tx().executeWithoutResult(status -> {
            for (var reminder : reminders)
                ops.db().sql("""
                    INSERT INTO reminder_delivery(scope_id,reminder_key,audience) VALUES(?,?,?) ON CONFLICT DO NOTHING
                    """).params(reminder.scopeId(),reminder.key(),audience).update();
        });
    }

    public Map<String, String> reminderAcks(List<String> childIds) {
        var visible = new LinkedHashMap<String, String>();
        for (String childId : childIds) {
            ops.db().sql("SELECT reminder_key, acknowledged_at FROM reminder_ack WHERE child_id=?").param(childId)
                .query((rs, row) -> visible.put(rs.getString(1),rs.getObject(2, java.time.OffsetDateTime.class).toString()))
                .list();
        }
        return visible;
    }

    public boolean collected(String medicationId) {
        return ops.db().sql("SELECT collected FROM collection_state WHERE prescription_id=?").param(medicationId)
            .query(Boolean.class).optional().orElse(false);
    }

    public void seedCollection(String prescription, String patient, boolean collected) {
        ops.db().sql("""
            INSERT INTO collection_state(prescription_id,patient_id,collected) VALUES(?,?,?) ON CONFLICT DO NOTHING
            """).params(prescription, patient, collected).update();
    }

    public void collect(ClinicalRecords.Record prescription, boolean collected, Actor actor, String requestId) {
        if (!actor.provider() && !actor.midwife()) throw ApiProblem.forbidden();
        check(actor, prescription.mother(), "Medication/" + prescription.id(), requestId);
        ops.tx().executeWithoutResult(status -> {
            ops.db().sql("""
                INSERT INTO collection_state(prescription_id,patient_id,collected) VALUES(?,?,?)
                ON CONFLICT(prescription_id) DO UPDATE SET collected=excluded.collected,changed_at=now()
                """).params(prescription.id(), prescription.mother(), collected).update();
            audit(actor, "COLLECTION", "Medication/" + prescription.id(), "SUCCESS", requestId);
        });
    }

    void project(JsonNode event) {
        UUID id = UUID.fromString(event.path("eventId").asText());
        String kind = event.path("recordType").asText();
        String type = event.path("eventType").asText();
        if (event.path("schemaVersion").asInt() != 1 || type.isBlank() || kind.isBlank())
            throw new IllegalArgumentException("Unsupported event envelope.");
        ops.tx().executeWithoutResult(status -> {
            int changed = ops.db().sql("""
                INSERT INTO processed_event(id,event_type,occurred_at) VALUES (?,?,?) ON CONFLICT DO NOTHING
                """).params(id, type, java.time.OffsetDateTime.parse(event.path("occurredAt").asText())).update();
            if (changed == 0 || !(kind.equals("observations") || kind.equals("appointments"))) return;
            var record = records.require(kind,event.path("recordId").asText());
            String flag = record.data().path("flag").asText();
            boolean missed = "MISSED".equals(record.data().path("status").asText());
            if (flag.isBlank() && !missed) return;
            ops.db().sql("""
                INSERT INTO alert(id,patient_id,severity,title,detail,date)
                VALUES(?,?,'WARNING',?,?,?) ON CONFLICT DO NOTHING
                """).params(id.toString(),record.mother(), missed ? "Missed appointment" : "Observation marked for review",
                    "The record was flagged for care-team review.",
                    Date.valueOf(record.data().path("date").asText(
                        java.time.OffsetDateTime.parse(event.path("occurredAt").asText()).toLocalDate().toString()))).update();
        });
    }

    public int processedEvents() {
        return ops.db().sql("SELECT count(*) FROM processed_event").query(Integer.class).single();
    }

    public List<Map<String,Object>> auditLog() {
        return ops.db().sql("SELECT * FROM operations_audit ORDER BY occurred_at DESC LIMIT 200")
            .query((rs,row) -> ClinicalRecords.auditRow(rs)).list();
    }

    private void check(Actor actor, String patient, String resource, String request) {
        if (!records.canRead(actor, patient)) {
            audit(actor, "ACCESS", resource, "DENIED", request);
            throw ApiProblem.forbidden();
        }
    }

    private void audit(Actor actor, String action, String resource, String outcome, String requestId) {
        ops.tx().executeWithoutResult(status -> {
            UUID id = UUID.randomUUID();
            ops.db().sql("""
                INSERT INTO operations_audit(id,actor_id,actor,role,action,resource,outcome,request_id)
                VALUES(?,?,?,?,?,?,?,?)
                """).params(id,actor.id(),actor.name(),actor.role(),action,resource,outcome,requestId).update();
            FhirAuditDelivery.enqueue(ops, id, "care-operations", actor, action, resource, outcome, requestId);
        });
    }
}
