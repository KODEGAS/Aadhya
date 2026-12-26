package com.adhya.clinical;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class WorkspaceService {
    private static final String CLINIC_TAG = "https://example.test/adhya/clinic";
    private static final List<String> CLINICAL_KEYS = List.of(
        "mothers", "pregnancies", "children", "appointments", "observations", "ultrasounds",
        "deliveries", "postpartumVisits", "medications", "medicationCollections", "clinics", "weightTrend");
    private static final List<String> CHDR_KEYS = List.of(
        "children", "growth", "vaccines", "visits", "feeding", "supplements", "assessments", "dental", "risks", "special");
    private final JdbcTemplate db;
    private final FhirAdapter fhir;
    private final FhirStore store;
    private final ObjectMapper json;
    private final DependencyProbe probe;
    private final CareCalendar calendar;

    WorkspaceService(JdbcTemplate db, FhirAdapter fhir, FhirStore store, ObjectMapper json, DependencyProbe probe, CareCalendar calendar) {
        this.db = db;
        this.fhir = fhir;
        this.store = store;
        this.json = json;
        this.probe = probe;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true)
    Map<String, Object> summary(ClinicalActorContext.Actor actor) {
        requireActor(actor);
        var clinical = new LinkedHashMap<String, Object>();
        CLINICAL_KEYS.forEach(key -> clinical.put(key, new ArrayList<ObjectNode>()));
        var chdr = new LinkedHashMap<String, Object>();
        CHDR_KEYS.forEach(key -> chdr.put(key, new ArrayList<ObjectNode>()));
        chdr.put("acks", Map.of());
        chdr.put("audit", new ArrayList<Map<String, Object>>());
        List<IndexRow> rows = visible(actor);
        for (IndexRow row : rows) {
            ObjectNode document = document(row);
            String clinicalKey = clinicalKey(row.kind());
            if ("mother".equals(row.kind())) document.put("fhirPatientId", row.fhirId());
            if ("medication-request".equals(row.kind())) document.put("fhirRequestId", row.fhirId())
                .put("fhirPatientId", row.subject()).put("patientId", row.motherId());
            if (actor.mother()) document.remove("history");
            if (clinicalKey != null && !(actor.admin() && !"clinics".equals(clinicalKey)))
                documents(clinical, clinicalKey).add(document);
            String chdrKey = chdrKey(row.kind());
            if (chdrKey != null && !actor.admin()) documents(chdr, chdrKey).add(document);
        }
        clinical.put("weightTrend", actor.mother() ? weightTrend(documents(clinical, "observations"), documents(clinical, "pregnancies")) : List.of());
        clinical.put("registrationsByMonth", actor.provider() ? registrations(documents(clinical, "mothers")) : List.of());
        if (!actor.admin()) {
            var sections = new LinkedHashMap<String, List<CareCalendar.Record>>();
            for (String key : CHDR_KEYS) sections.put(key, documents(chdr, key).stream()
                .map(record -> new CareCalendar.Record(record.path("id").asText(), record)).toList());
            chdr.put("forecasts", calendar.forecasts(sections.get("children"), sections.get("vaccines")));
            if (!actor.mother()) chdr.put("audit", childAudit(rows));
        }
        return Map.of("clinical", clinical, "chdr", chdr, "alerts", List.of(), "audit", commandAudit(rows, actor.admin()));
    }

    @Transactional(readOnly = true)
    List<CareCalendar.Reminder> reminders(ClinicalActorContext.Actor actor) {
        requireActor(actor);
        if (actor.admin()) return List.of();
        var sections = new LinkedHashMap<String, List<CareCalendar.Record>>();
        for (IndexRow row : visible(actor)) {
            String group = chdrKey(row.kind());
            if (group != null) sections.computeIfAbsent(group, ignored -> new ArrayList<>())
                .add(new CareCalendar.Record(row.id(), document(row)));
        }
        return calendar.reminders(actor, sections.getOrDefault("children", List.of()), sections);
    }

    @Transactional
    ObjectNode createClinic(ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireActor(actor);
        if (!actor.admin()) throw new ApiProblem(HttpStatus.FORBIDDEN, "Clinic registration requires an administrator.");
        requireRequestId(requestId);
        ObjectNode normalized = json.createObjectNode();
        normalized.put("name", text(input, "name", 120));
        normalized.put("district", text(input, "district", 100));
        String type = text(input, "type", 40);
        if (!type.equals("MOH clinic") && !type.equals("Hospital")) throw ApiProblem.bad("Clinic type is not supported.");
        normalized.put("type", type);
        normalized.put("address", text(input, "address", 300));
        normalized.put("phone", optional(input, "phone", 80));
        normalized.put("lead", optional(input, "lead", 100));
        normalized.putArray("sessions");
        String hash = hash(normalized.toString());
        Map<String, Object> prior = command(requestId);
        if (prior != null) {
            if (!hash.equals(column(prior, "request_hash")))
                throw ApiProblem.conflict("This Idempotency-Key was already used with a different request.");
            String recordId = column(prior, "record_id");
            return document(new IndexRow("clinic", recordId, null, null, null, "Organization",
                "organization-" + recordId, "organization-" + recordId));
        }
        String id = idFor("clinic", requestId);
        ObjectNode record = normalized.deepCopy().put("id", id);
        String organizationId = "organization-" + id;
        String locationId = "location-" + id;
        ObjectNode existing = store.read("Organization", organizationId);
        if (existing != null && !hash.equals(fhir.commandHash(existing)))
            throw ApiProblem.conflict("This Idempotency-Key was already used with a different request.");
        ObjectNode organization = organization(organizationId, record);
        fhir.attachRecord(organization, record);
        ObjectNode location = location(locationId, organizationId, record);
        fhir.commit(requestId, actor.id(), record.path("name").asText(), hash, organization, location);
        try {
            db.update("""
                INSERT INTO clinical_index(kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id)
                VALUES(?,?,?,?,?,?,?,?)
                """, "clinic", id, null, record.path("name").asText(), null, "Organization", organizationId, organizationId);
            db.update("""
                INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id,fhir_resource_type,fhir_resource_id,subject_fhir_id)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """, requestId, "clinic", id, hash, "APPLIED", actor.id(), actor.role(), requestId, "Organization", organizationId, organizationId);
        } catch (DuplicateKeyException duplicate) {
            Map<String, Object> raced = command(requestId);
            if (raced != null && hash.equals(column(raced, "request_hash")))
                return document(new IndexRow("clinic", id, null, null, null, "Organization", organizationId, organizationId));
            throw ApiProblem.conflict("This Idempotency-Key was already used with a different request.");
        }
        return record;
    }

    @Transactional(readOnly = true)
    Map<String, Object> report(ClinicalActorContext.Actor actor) {
        requireActor(actor);
        if (!actor.provider() && !actor.admin())
            throw new ApiProblem(HttpStatus.FORBIDDEN, "Clinical provider access is required.");
        List<IndexRow> rows = actor.admin()
            ? rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index")
            : visible(actor);
        long mothers = rows.stream().filter(row -> "mother".equals(row.kind())).count();
        long highRisk = rows.stream().filter(row -> "pregnancy".equals(row.kind()))
            .filter(row -> "HIGH".equals(document(row).path("risk").asText())).count();
        long deliveries = rows.stream().filter(row -> "delivery".equals(row.kind())).count();
        long completed = store.search("Appointment", "status", "fulfilled").stream()
            .filter(resource -> actor.admin() || actor.clinic().equals(clinicTag(resource))).count();
        List<ObjectNode> clinics = rows.stream().filter(row -> "clinic".equals(row.kind())).map(this::document).toList();
        return Map.of("clinics", clinics, "mothers", mothers, "highRisk", highRisk, "completedVisits", completed, "deliveries", deliveries);
    }

    Map<String, String> assignment(String clinic, String opd) {
        Integer clinics = db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='clinic' AND clinic=?", Integer.class, clinic);
        if (clinics == null || clinics == 0) throw ApiProblem.absent();
        if (opd == null || opd.isBlank()) return Map.of();
        List<Map<String, Object>> mothers = db.queryForList("""
            SELECT i.id FROM clinical_opd o
            JOIN clinical_index i ON i.kind='mother' AND i.id=o.mother_id
            WHERE o.opd_key=? AND i.clinic=?
            """, opd.strip().toLowerCase(java.util.Locale.ROOT), clinic);
        if (mothers.isEmpty()) throw ApiProblem.absent();
        return Map.of("patientId", column(mothers.get(0), "id"));
    }

    Map<String, Object> health(ClinicalActorContext.Actor actor) {
        requireActor(actor);
        if (!actor.admin()) throw new ApiProblem(HttpStatus.FORBIDDEN, "Platform health requires an administrator.");
        boolean fhirUp = probe.up("fhir");
        Integer pending = db.queryForObject("SELECT count(*) FROM clinical_outbox WHERE published_at IS NULL", Integer.class);
        return Map.of(
            "api", "online",
            "iam", probe.up("iam") ? "online" : "offline",
            "clinical", fhirUp ? "online" : "degraded",
            "operations", probe.up("operations") ? "online" : "offline",
            "kafka", "not-checked",
            "processedEvents", 0,
            "pendingEvents", pending == null ? 0 : pending,
            "deadLetters", 0);
    }

    private ObjectNode organization(String id, ObjectNode record) {
        var resource = json.createObjectNode().put("resourceType", "Organization").put("id", id).put("active", true).put("name", record.path("name").asText());
        resource.putArray("type").addObject().put("text", record.path("type").asText());
        resource.putArray("address").addObject().put("text", record.path("address").asText()).put("district", record.path("district").asText());
        if (!record.path("phone").asText().isBlank())
            resource.putArray("telecom").addObject().put("system", "phone").put("value", record.path("phone").asText());
        return resource;
    }

    private ObjectNode location(String id, String organizationId, ObjectNode record) {
        var resource = json.createObjectNode().put("resourceType", "Location").put("id", id).put("status", "active").put("name", record.path("name").asText());
        resource.putObject("managingOrganization").put("reference", "Organization/" + organizationId);
        resource.putObject("address").put("text", record.path("address").asText()).put("district", record.path("district").asText());
        return resource;
    }

    private List<IndexRow> visible(ClinicalActorContext.Actor actor) {
        if (actor.admin()) return visibleClinics();
        if (actor.mother()) {
            var mine = new ArrayList<>(rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE mother_id=?", actor.patientId()));
            mine.addAll(rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='clinic' AND clinic=?", actor.clinic()));
            return mine;
        }
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE clinic=?", actor.clinic());
    }

    private List<IndexRow> visibleClinics() {
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='clinic'");
    }

    private ObjectNode document(IndexRow row) {
        ObjectNode data = fhir.recordOf(store.read(row.fhirType(), row.fhirId()));
        if (data == null) throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
        return data;
    }

    private List<Map<String, Object>> weightTrend(List<ObjectNode> observations, List<ObjectNode> pregnancies) {
        var trend = new ArrayList<Map<String, Object>>();
        for (ObjectNode observation : observations) {
            if (!"Weight".equalsIgnoreCase(observation.path("type").asText())) continue;
            ObjectNode pregnancy = pregnancies.stream().filter(item -> item.path("id").asText().equals(observation.path("pregnancyId").asText())).findFirst().orElse(null);
            if (pregnancy == null || pregnancy.path("lmp").asText().isBlank()) continue;
            try {
                long week = ChronoUnit.WEEKS.between(LocalDate.parse(pregnancy.path("lmp").asText()), LocalDate.parse(observation.path("date").asText()));
                double weight = Double.parseDouble(observation.path("value").asText());
                trend.add(Map.of("week", week, "weight", weight));
            } catch (RuntimeException ignored) {
                // A weight point without a dated pregnancy stays out of the chart.
            }
        }
        return trend;
    }

    private List<Map<String, Object>> registrations(List<ObjectNode> mothers) {
        var months = new TreeMap<String, Long>();
        for (ObjectNode mother : mothers) {
            String registered = mother.path("registeredAt").asText();
            if (registered.length() >= 7) months.merge(registered.substring(0, 7), 1L, Long::sum);
        }
        return months.entrySet().stream().map(entry -> Map.<String, Object>of("month", entry.getKey(), "count", entry.getValue())).toList();
    }

    private List<Map<String, Object>> childAudit(List<IndexRow> rows) {
        var audit = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> command : commands(rows)) {
            String kind = column(command, "kind");
            if (chdrKey(kind) == null || "child".equals(kind)) continue;
            IndexRow subject = rows.stream().filter(row -> row.kind().equals(kind) && row.id().equals(column(command, "record_id"))).findFirst().orElse(null);
            if (subject == null || subject.linkId() == null) continue;
            audit.add(Map.of(
                "id", column(command, "request_id"),
                "at", column(command, "created_at"),
                "by", column(command, "actor_user_id"),
                "action", "CREATE",
                "collection", chdrKey(kind),
                "recordId", column(command, "record_id"),
                "childId", subject.linkId()));
        }
        return audit;
    }

    private List<Map<String, Object>> commandAudit(List<IndexRow> rows, boolean admin) {
        List<Map<String, Object>> source = admin
            ? db.queryForList("SELECT request_id,kind,record_id,state,created_at,actor_user_id,actor_role FROM clinical_command ORDER BY created_at DESC LIMIT 100")
            : commands(rows);
        return source.stream().map(command -> Map.<String, Object>of(
            "id", column(command, "request_id"),
            "at", column(command, "created_at"),
            "actor", column(command, "actor_user_id"),
            "role", column(command, "actor_role"),
            "action", "CREATE",
            "resource", column(command, "kind") + "/" + column(command, "record_id"),
            "outcome", "APPLIED".equals(column(command, "state")) ? "SUCCESS" : "DENIED")).toList();
    }

    private List<Map<String, Object>> commands(List<IndexRow> rows) {
        if (rows.isEmpty()) return List.of();
        var commands = new ArrayList<Map<String, Object>>();
        for (IndexRow row : rows) {
            commands.addAll(db.queryForList(
                "SELECT request_id,kind,record_id,state,created_at,actor_user_id,actor_role FROM clinical_command WHERE kind=? AND record_id=? ORDER BY created_at DESC",
                row.kind(), row.id()));
        }
        return commands;
    }

    private Map<String, Object> command(String requestId) {
        List<Map<String, Object>> rows = db.queryForList("SELECT request_id,kind,record_id,request_hash FROM clinical_command WHERE request_id=?", requestId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<IndexRow> rows(String sql, Object... args) {
        return db.query(sql, (rs, row) -> new IndexRow(rs.getString("kind"), rs.getString("id"), rs.getString("mother_id"),
            rs.getString("clinic"), rs.getString("link_id"), rs.getString("fhir_resource_type"),
            rs.getString("fhir_resource_id"), rs.getString("subject_fhir_id")), args);
    }

    @SuppressWarnings("unchecked")
    private static List<ObjectNode> documents(Map<String, Object> bucket, String key) {
        return (List<ObjectNode>) bucket.get(key);
    }

    private static String clinicTag(ObjectNode resource) {
        for (var tag : resource.path("meta").path("tag"))
            if (CLINIC_TAG.equals(tag.path("system").asText())) return tag.path("code").asText();
        return "";
    }

    private static String clinicalKey(String kind) {
        return switch (kind) {
            case "mother" -> "mothers";
            case "pregnancy" -> "pregnancies";
            case "child" -> "children";
            case "observation" -> "observations";
            case "ultrasound" -> "ultrasounds";
            case "delivery" -> "deliveries";
            case "postpartum" -> "postpartumVisits";
            case "medication-request" -> "medications";
            case "clinic" -> "clinics";
            default -> null;
        };
    }

    private static String chdrKey(String kind) {
        return switch (kind) {
            case "child" -> "children";
            case "growth" -> "growth";
            case "vaccine" -> "vaccines";
            case "visit" -> "visits";
            case "feeding" -> "feeding";
            case "supplement" -> "supplements";
            case "assessment" -> "assessments";
            case "dental" -> "dental";
            case "risk" -> "risks";
            case "special" -> "special";
            default -> null;
        };
    }

    private static String column(Map<String, Object> row, String name) {
        if (row.containsKey(name) && row.get(name) != null) return String.valueOf(row.get(name));
        String upper = name.toUpperCase(java.util.Locale.ROOT);
        return row.get(upper) == null ? "" : String.valueOf(row.get(upper));
    }

    private static void requireActor(ClinicalActorContext.Actor actor) {
        if (actor == null || actor.id() == null || actor.id().isBlank())
            throw new ApiProblem(HttpStatus.UNAUTHORIZED, "An authenticated user is required.");
    }

    private static void requireRequestId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._-]{1,80}"))
            throw ApiProblem.bad("A valid Idempotency-Key is required.");
    }

    private static String text(ObjectNode input, String field, int max) {
        String value = input.path(field).asText("").strip();
        if (value.isBlank() || value.length() > max) throw ApiProblem.bad(field + " is required.");
        return value;
    }

    private static String optional(ObjectNode input, String field, int max) {
        String value = input.path(field).asText("").strip();
        if (value.length() > max) throw ApiProblem.bad(field + " is too long.");
        return value;
    }

    private static String idFor(String scope, String requestId) {
        return UUID.nameUUIDFromBytes((scope + ":" + requestId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private record IndexRow(String kind, String id, String motherId, String clinic, String linkId,
                            String fhirType, String fhirId, String subject) {}
}
