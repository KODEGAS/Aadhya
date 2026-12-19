package com.adhya.clinical;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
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
    private final boolean jsonb;
    private final CareCalendar calendar;

    ClinicalService(JdbcTemplate db, FhirAdapter fhir, ObjectMapper json, CareCalendar calendar) {
        this.db = db;
        this.fhir = fhir;
        this.json = json;
        this.calendar = calendar;
        this.jsonb = postgres(db);
    }

    @Transactional
    Map<String, Object> registerMother(ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.admin()) throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical provider access is required.");
        requireRequestId(requestId);
        String opd = required(input, "opd");
        String name = required(input, "name");
        String dob = required(input, "dob");
        if (LocalDate.parse(dob).isAfter(LocalDate.now())) throw ApiProblem.bad("Date of birth cannot be in the future.");
        String id = idFor("mother", requestId);
        ObjectNode record = input.deepCopy().put("id", id).put("clinic", actor.clinic()).put("registeredAt", LocalDate.now().toString());
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String fhirId = "mother-" + id;
        guard("Patient", fhirId, hash);
        ObjectNode resource = fhir.patient(id, name, dob, opd);
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), actor.clinic(), hash, resource);
        remember("mother", id, id, actor.clinic(), null, opd.toLowerCase(), "Patient", fhirId, fhirId,
            requestId, hash, actor, "clinical.patient.upserted.v1", record);
        return response("mother", id, record, "Patient/" + fhirId);
    }

    @Transactional
    void recordAppointmentEncounter(String appointmentId, ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.midwife())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical visit access is required.");
        if (!appointmentId.matches("appointment-[A-Za-z0-9.-]{1,52}")) throw ApiProblem.bad("Invalid appointment reference.");
        ObjectNode appointment = fhir.find("Appointment", appointmentId);
        if (appointment == null || !"fulfilled".equals(appointment.path("status").asText())) throw ApiProblem.absent();
        String patient = "";
        for (var participant : appointment.path("participant")) {
            String reference = participant.path("actor").path("reference").asText();
            if (reference.startsWith("Patient/")) {
                if (!patient.isEmpty()) throw ApiProblem.bad("Only single-patient bookings are supported.");
                patient = reference.substring("Patient/".length());
            }
        }
        Index subject = subject(patient);
        authorize(actor, subject.motherId(), subject.clinic());
        String id = idFor("visit", appointmentId);
        db.queryForList("SELECT id FROM clinical_index WHERE kind=? AND id=? FOR UPDATE", subject.kind(), subject.id());
        if (index("clinic-visit", id) != null) return;
        String fhirId = "visit-" + id;
        String commandId = "visit-" + id;
        String hash = hash(appointmentId + ":" + patient);
        guard("Encounter", fhirId, hash);
        String date = java.time.OffsetDateTime.parse(appointment.path("start").asText()).toInstant()
            .atZone(java.time.ZoneId.of("Asia/Colombo")).toLocalDate().toString();
        ObjectNode record = json.createObjectNode().put("id", id).put("date", date)
            .put("appointmentId", appointmentId).put("status", "COMPLETED");
        ObjectNode encounter = fhir.section("Encounter", fhirId, patient, record);
        encounter.putArray("appointment").addObject().put("reference", "Appointment/" + appointmentId);
        encounter.putObject("period").put("start", appointment.path("start").asText()).put("end", appointment.path("end").asText());
        fhir.attachRecord(encounter, record);
        if (fhir.find("Encounter", fhirId) == null) fhir.commit(commandId, actor.id(), subject.clinic(), hash, encounter);
        remember("clinic-visit", id, subject.motherId(), subject.clinic(), null, null, "Encounter", fhirId,
            patient, commandId, hash, actor, "clinical.visit.recorded.v1", record);
    }

    ObjectNode exportPatient(String id, boolean everything, int page, ClinicalActorContext.Actor actor) {
        if (page < 1 || page > 1000) throw ApiProblem.bad("Invalid export page.");
        if (!actor.provider() && !actor.mother())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Record export is not authorized.");
        Index row = subject(id);
        authorize(actor, row.motherId(), row.clinic());
        if (!everything) {
            ObjectNode patient = fhir.find("Patient", row.fhirId());
            if (patient == null) throw ApiProblem.absent();
            auditExport(row, actor);
            return exportResource(patient);
        }
        var bundle = fhir.patientEverything(row.fhirId());
        if (bundle == null) throw ApiProblem.absent();
        String ref = "Patient/" + row.fhirId();
        var scoped = new java.util.ArrayList<ObjectNode>();
        for (var entry : bundle.path("entry")) {
            if (!(entry.path("resource") instanceof ObjectNode item)) continue;
            String type = item.path("resourceType").asText();
            boolean included = switch (type) {
                case "Patient" -> row.fhirId().equals(item.path("id").asText());
                case "Immunization", "ImmunizationRecommendation", "EpisodeOfCare" -> ref.equals(item.path("patient").path("reference").asText());
                case "Appointment" -> java.util.stream.StreamSupport.stream(item.path("participant").spliterator(), false)
                    .anyMatch(participant -> ref.equals(participant.path("actor").path("reference").asText()));
                case "Observation", "DiagnosticReport", "Encounter", "Condition", "QuestionnaireResponse", "MedicationRequest", "MedicationDispense" ->
                    ref.equals(item.path("subject").path("reference").asText());
                default -> false;
            };
            if (included) scoped.add(exportResource(item));
        }
        scoped.sort(java.util.Comparator.comparing(item -> item.path("resourceType").asText() + "/" + item.path("id").asText()));
        var result = json.createObjectNode().put("resourceType", "Bundle").put("type", "searchset").put("total", scoped.size());
        var entries = result.putArray("entry");
        scoped.stream().skip((page - 1L) * 100).limit(100).forEach(item -> entries.addObject().set("resource", item));
        if (scoped.size() > page * 100) result.putArray("link").addObject().put("relation", "next")
            .put("url", "/api/v1/fhir/Patient/" + row.id() + "/$everything?page=" + (page + 1));
        auditExport(row, actor);
        return result;
    }

    private ObjectNode exportResource(ObjectNode source) {
        ObjectNode copy = source.deepCopy();
        if (copy.path("extension") instanceof com.fasterxml.jackson.databind.node.ArrayNode extensions) {
            for (int i = extensions.size() - 1; i >= 0; i--) {
                String url = extensions.path(i).path("url").asText();
                if (FhirAdapter.RECORD.equals(url) || FhirAdapter.COMMAND_HASH.equals(url)) extensions.remove(i);
            }
            if (extensions.isEmpty()) copy.remove("extension");
        }
        return copy;
    }

    private void auditExport(Index row, ClinicalActorContext.Actor actor) {
        db.update("INSERT INTO clinical_access_audit(id,actor_id,role,action,resource) VALUES(?,?,?,?,?)",
            UUID.randomUUID(), actor.id(), actor.role(), "EXPORT", "Patient/" + row.fhirId());
    }

    @Transactional(readOnly = true)
    Map<String, Object> getMother(String id, ClinicalActorContext.Actor actor) {
        Index row = requireIndex("mother", id);
        authorize(actor, row.motherId(), row.clinic());
        return readRecord(row);
    }

    @Transactional
    Map<String, Object> createPregnancy(String motherId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.admin()) throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical provider access is required.");
        requireRequestId(requestId);
        Index mother = requireIndex("mother", motherId);
        authorize(actor, mother.motherId(), mother.clinic());
        String lmp = required(input, "lmp");
        LocalDate.parse(lmp);
        String id = idFor("pregnancy", requestId);
        ObjectNode record = input.deepCopy().put("id", id).put("motherId", motherId).put("status", "ACTIVE").put("clinic", mother.clinic());
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String fhirId = "pregnancy-" + id;
        guard("EpisodeOfCare", fhirId, hash);
        ObjectNode resource = fhir.pregnancy(id, motherId, lmp);
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), mother.clinic(), hash, resource);
        remember("pregnancy", id, motherId, mother.clinic(), motherId, null, "EpisodeOfCare", fhirId, "mother-" + motherId,
            requestId, hash, actor, "clinical.pregnancy.created.v1", record);
        return response("pregnancy", id, record, "EpisodeOfCare/" + fhirId);
    }

    @Transactional(readOnly = true)
    Map<String, Object> getPregnancy(String id, ClinicalActorContext.Actor actor) {
        Index row = requireIndex("pregnancy", id);
        authorize(actor, row.motherId(), row.clinic());
        return readRecord(row);
    }

    @Transactional
    Map<String, Object> createObservation(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        requireRequestId(requestId);
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        required(input, "date"); required(input, "type"); required(input, "value");
        String id = idFor("observation", requestId);
        ObjectNode record = input.deepCopy().put("id", id).put("pregnancyId", pregnancyId).put("recordedBy", actor.name());
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String fhirId = "observation-" + id;
        guard("Observation", fhirId, hash);
        ObjectNode resource = fhir.observation(id, pregnancy.motherId(), pregnancyId, record);
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), pregnancy.clinic(), hash, resource);
        remember("observation", id, pregnancy.motherId(), pregnancy.clinic(), pregnancyId, null, "Observation", fhirId,
            "mother-" + pregnancy.motherId(), requestId, hash, actor, "clinical.observation.recorded.v1", record);
        return response("observation", id, record, "Observation/" + fhirId);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> observations(String pregnancyId, ClinicalActorContext.Actor actor) {
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        return list("observation", pregnancyId).stream().map(this::readRecord).toList();
    }

    @Transactional
    Map<String, Object> createUltrasound(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        requireRequestId(requestId);
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        required(input, "date"); required(input, "type");
        String id = idFor("ultrasound", requestId);
        ObjectNode record = input.deepCopy().put("id", id).put("pregnancyId", pregnancyId).put("sonographer", actor.name());
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String fhirId = "ultrasound-" + id;
        guard("DiagnosticReport", fhirId, hash);
        ObjectNode resource = fhir.ultrasound(id, pregnancy.motherId(), pregnancyId, record);
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), pregnancy.clinic(), hash, resource);
        remember("ultrasound", id, pregnancy.motherId(), pregnancy.clinic(), pregnancyId, null, "DiagnosticReport", fhirId,
            "mother-" + pregnancy.motherId(), requestId, hash, actor, "clinical.ultrasound.recorded.v1", record);
        return response("ultrasound", id, record, "DiagnosticReport/" + fhirId);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> ultrasounds(String pregnancyId, ClinicalActorContext.Actor actor) {
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        return list("ultrasound", pregnancyId).stream().map(this::readRecord).toList();
    }

    @Transactional
    Map<String, Object> recordDelivery(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        requireRequestId(requestId);
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        required(input, "date");
        if (!input.path("baby").isObject()) throw ApiProblem.bad("Newborn details are required.");
        ObjectNode baby = (ObjectNode) input.path("baby");
        required(baby, "sex"); required(baby, "weightKg");
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        if (index("delivery", pregnancyId) != null)
            throw ApiProblem.conflict("Delivery is already recorded.");
        String childId = UUID.nameUUIDFromBytes(("child:" + pregnancyId).getBytes(StandardCharsets.UTF_8)).toString();
        ObjectNode child = baby.deepCopy().put("id", childId).put("childId", childId)
            .put("motherId", pregnancy.motherId()).put("pregnancyId", pregnancyId)
            .put("name", baby.path("name").asText("Newborn")).put("dob", input.path("date").asText())
            .put("regNo", "DELIVERY-" + pregnancyId).put("clinic", pregnancy.clinic())
            .put("motherAccountId", pregnancy.motherId()).put("regDate", input.path("date").asText());
        child.set("birthWeightKg", baby.path("weightKg"));
        child.put("motherName", document(requireIndex("mother", pregnancy.motherId())).path("name").asText());
        ObjectNode delivery = input.deepCopy().put("id", pregnancyId).put("pregnancyId", pregnancyId)
            .put("childId", childId).put("attendant", actor.name()).put("clinic", pregnancy.clinic());
        ObjectNode childResource = fhir.child(childId, child);
        ObjectNode deliveryResource = fhir.delivery(pregnancyId, pregnancy.motherId(), pregnancyId, delivery, childId);
        fhir.attachRecord(childResource, child);
        fhir.attachRecord(deliveryResource, delivery);
        guard("Patient", "child-" + childId, hash);
        guard("Encounter", "delivery-" + pregnancyId, hash);
        fhir.commit(requestId, actor.id(), pregnancy.clinic(), hash, childResource, deliveryResource);
        remember("child", childId, pregnancy.motherId(), pregnancy.clinic(), pregnancyId, null, "Patient", "child-" + childId,
            "child-" + childId, idFor("child-command", requestId), hash, actor, "clinical.child.linked.v1", child);
        remember("delivery", pregnancyId, pregnancy.motherId(), pregnancy.clinic(), pregnancyId, null, "Encounter",
            "delivery-" + pregnancyId, "mother-" + pregnancy.motherId(), requestId, hash, actor,
            "clinical.delivery.recorded.v1", delivery);
        return response("delivery", pregnancyId, delivery, "Encounter/delivery-" + pregnancyId);
    }

    @Transactional(readOnly = true)
    Map<String, Object> getDelivery(String pregnancyId, ClinicalActorContext.Actor actor) {
        Index row = requireIndex("delivery", pregnancyId);
        authorize(actor, row.motherId(), row.clinic());
        return readRecord(row);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> children(ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.midwife() && !actor.mother())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical access is required.");
        String sql = actor.mother()
            ? "SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='child' AND mother_id=?"
            : "SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='child' AND clinic=?";
        String arg = actor.mother() ? actor.patientId() : actor.clinic();
        return rows(sql, arg).stream().map(this::readRecord).toList();
    }

    @Transactional(readOnly = true)
    Map<String, Object> getChild(String id, ClinicalActorContext.Actor actor) {
        Index row = requireIndex("child", id);
        authorize(actor, row.motherId(), row.clinic());
        return readRecord(row);
    }

    @Transactional
    Map<String, Object> createMedicationRequest(String patientId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        requireRequestId(requestId);
        Index subject = subject(patientId);
        authorize(actor, subject.motherId(), subject.clinic());
        required(input, "medication");
        required(input, "dosage");
        String id = idFor("medication-request", requestId);
        ObjectNode record = input.deepCopy().put("id", id).put("name", required(input, "medication"))
            .put("dose", required(input, "dosage"));
        String hash = hash(actor.id() + ":" + patientId + ":" + input);
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String fhirId = "medication-request-" + id;
        guard("MedicationRequest", fhirId, hash);
        ObjectNode resource = fhir.medicationRequest(id, subject.fhirId(), actor.id(), input);
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), subject.clinic(), hash, resource);
        remember("medication-request", id, subject.motherId(), subject.clinic(), nullable(input, "pregnancyId"), null,
            "MedicationRequest", fhirId, subject.fhirId(), requestId, hash, actor, "clinical.medication.requested.v1", record);
        return medicationView(requireIndex("medication-request", id), record);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> medicationRequests(String patientId, ClinicalActorContext.Actor actor) {
        Index subject = subject(patientId);
        authorize(actor, subject.motherId(), subject.clinic());
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='medication-request' AND subject_fhir_id=?",
            subject.fhirId()).stream().map(this::readRecord).toList();
    }

    @Transactional
    Map<String, Object> createChdrRecord(String childId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireProvider(actor);
        requireRequestId(requestId);
        Index child = requireIndex("child", childId);
        authorize(actor, child.motherId(), child.clinic());
        String type = required(input, "type");
        String id = idFor("chdr-" + type, requestId);
        ObjectNode record = input.deepCopy().put("id", id);
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String patientId = "child-" + childId;
        ObjectNode resource;
        String fhirType;
        String fhirId;
        if ("questionnaire".equals(type)) {
            resource = fhir.questionnaireResponse(id, patientId, actor.id(), input);
            fhirType = "QuestionnaireResponse";
            fhirId = resource.path("id").asText();
        } else if ("immunization".equals(type)) {
            resource = fhir.immunization(id, patientId, actor.id(), input);
            fhirType = "Immunization";
            fhirId = resource.path("id").asText();
        } else {
            required(input, "date");
            resource = fhir.childObservation(id, patientId, actor.id(), input);
            fhirType = "Observation";
            fhirId = resource.path("id").asText();
        }
        guard(fhirType, fhirId, hash);
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), child.clinic(), hash, resource);
        String kind = "chdr-" + fhirType;
        remember(kind, id, child.motherId(), child.clinic(), childId, null, fhirType, fhirId, patientId,
            requestId, hash, actor, "clinical.chdr.recorded.v1", record);
        return chdrView(requireIndex(kind, id), record);
    }

    @Transactional(readOnly = true)
    List<ObjectNode> mothers(ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.midwife() && !actor.admin())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical access is required.");
        if (actor.admin()) return List.of();
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='mother' AND clinic=?",
            actor.clinic()).stream().map(row -> document(row)).toList();
    }

    @Transactional(readOnly = true)
    List<ObjectNode> pregnancies(ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.midwife() && !actor.admin())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical access is required.");
        if (actor.admin()) return List.of();
        String sql = actor.mother()
            ? "SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='pregnancy' AND mother_id=?"
            : "SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind='pregnancy' AND clinic=?";
        return rows(sql, actor.mother() ? actor.patientId() : actor.clinic()).stream().map(this::document).toList();
    }

    @Transactional
    ObjectNode createPostpartum(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        return createLinked("postpartum", "Encounter", "postpartum-", pregnancy, pregnancy.id(), "mother-" + pregnancy.motherId(),
            input, requestId, actor, "clinical.postpartum.recorded.v1");
    }

    @Transactional(readOnly = true)
    List<ObjectNode> postpartum(String pregnancyId, ClinicalActorContext.Actor actor) {
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        return list("postpartum", pregnancyId).stream().map(this::document).toList();
    }

    @Transactional
    ObjectNode registerChild(ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.midwife() && !actor.admin())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical provider access is required.");
        requireRequestId(requestId);
        required(input, "name");
        required(input, "dob");
        required(input, "sex");
        String motherId = nullable(input, "motherId");
        if (motherId == null) motherId = nullable(input, "motherAccountId");
        String existingId = nullable(input, "existingChildId");
        String clinic = actor.clinic();
        if (motherId != null) {
            Index mother = requireIndex("mother", motherId);
            authorize(actor, mother.motherId(), mother.clinic());
            clinic = mother.clinic();
        }
        Index existing = existingId == null ? null : requireIndex("child", existingId);
        if (existing != null) {
            authorize(actor, existing.motherId(), existing.clinic());
            if (motherId == null || !motherId.equals(existing.motherId())) throw ApiProblem.bad("Choose the linked maternal record.");
            clinic = existing.clinic();
        }
        String hash = hash(actor.id() + ":child-registration:" + input);
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return (ObjectNode) prior.get("data");
        String id = existing == null ? idFor("child-registration", requestId) : existing.id();
        ObjectNode record = existing == null ? json.createObjectNode() : document(existing);
        if (existing != null && (!record.path("dob").equals(input.path("dob")) || !record.path("sex").equals(input.path("sex"))))
            throw ApiProblem.conflict("Birth date or sex differs from the delivery record.");
        ObjectNode registration = input.deepCopy();
        registration.remove(List.of("existingChildId", "id", "childId", "pregnancyId", "motherId", "motherAccountId", "clinic", "phmId"));
        if (existing != null && record.hasNonNull("birthWeightKg")) registration.remove("birthWeightKg");
        record.setAll(registration);
        record.put("id", id).put("childId", id).put("clinic", clinic).put("phmId", actor.id());
        if (motherId != null) record.put("motherId", motherId).put("motherAccountId", motherId)
            .put("motherName", document(requireIndex("mother", motherId)).path("name").asText());
        String registrationNumber = nullable(input, "regNo");
        if (registrationNumber != null) {
            if (registrationNumber.length() > 64) throw ApiProblem.bad("The registration number is too long.");
            String key = registrationNumber.toLowerCase(java.util.Locale.ROOT);
            List<String> assigned = db.queryForList("SELECT child_id FROM clinical_chdr_identifier WHERE registration_key=?", String.class, key);
            if (!assigned.isEmpty() && !id.equals(assigned.getFirst())) throw ApiProblem.conflict("The registration number is already in use.");
            if (assigned.isEmpty()) {
                try { db.update("INSERT INTO clinical_chdr_identifier(registration_key,child_id) VALUES(?,?)", key, id); }
                catch (org.springframework.dao.DuplicateKeyException duplicate) { throw ApiProblem.conflict("The registration number is already in use."); }
            }
        }
        String fhirId = "child-" + id;
        ObjectNode resource = fhir.child(id, record);
        fhir.attachRecord(resource, record);
        if (existing == null) {
            guard("Patient", fhirId, hash);
            fhir.commit(requestId, actor.id(), clinic, hash, resource);
            remember("child", id, motherId == null ? id : motherId, clinic, motherId, null, "Patient", fhirId, fhirId,
                requestId, hash, actor, "clinical.child.registered.v1", record);
        } else {
            fhir.commitRevision(requestId, actor.id(), clinic, hash, "CHDR registration for the existing newborn", resource);
            db.update("""
                INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id,fhir_resource_type,fhir_resource_id,subject_fhir_id)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """, requestId, "child", id, hash, "APPLIED", actor.id(), actor.role(), requestId, "Patient", fhirId, fhirId);
        }
        return record;
    }

    @Transactional
    ObjectNode createSection(String childId, String section, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        Section mapped = section(section);
        Index child = requireIndex("child", childId);
        authorize(actor, child.motherId(), child.clinic());
        ObjectNode data = ChildRecordInput.validate(section, input, document(child));
        if (actor.mother()) data.remove(List.of("referral", "followUp", "reviewRequired"));
        if ("vaccinations".equals(section) || "special-care".equals(section)) data.put("officer", actor.name());
        if ("supplements".equals(section)) data.put("worker", actor.name());
        return createLinked(mapped.kind(), mapped.fhirType(), mapped.prefix(), child, childId, "child-" + childId,
            data, requestId, actor, "clinical." + mapped.kind() + ".recorded.v1");
    }

    @Transactional(readOnly = true)
    List<ObjectNode> sectionRecords(String childId, String section, ClinicalActorContext.Actor actor) {
        Section mapped = section(section);
        Index child = requireIndex("child", childId);
        authorize(actor, child.motherId(), child.clinic());
        return list(mapped.kind(), childId).stream().map(row -> {
            ObjectNode record = document(row);
            if (actor.mother()) record.remove("history");
            return record;
        }).toList();
    }

    CareCalendar.Forecast vaccineForecast(String childId, ClinicalActorContext.Actor actor) {
        Index child = requireIndex("child", childId);
        authorize(actor, child.motherId(), child.clinic());
        if (!actor.mother() && !actor.provider() && !actor.midwife())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Child care access is required.");
        var administered = list("vaccine", childId).stream()
            .map(row -> new CareCalendar.Record(row.id(), document(row))).toList();
        return calendar.forecast(new CareCalendar.Record(childId, document(child)), administered, CareSchedule.today());
    }

    @Transactional
    CareCalendar.Forecast publishForecast(String childId, String requestId, ClinicalActorContext.Actor actor) {
        if (!actor.midwife() && !actor.provider())
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Child care access is required.");
        requireRequestId(requestId);
        Index child = requireIndex("child", childId);
        var forecast = vaccineForecast(childId, actor);
        if (forecast.policyVersion() == null || forecast.entries().isEmpty())
            throw ApiProblem.conflict("No active vaccination policy applies to this child.");
        String resourceId = "forecast-" + childId;
        String hash = hash(actor.id() + ":" + childId + ":forecast");
        db.queryForList("SELECT id FROM clinical_index WHERE kind='child' AND id=? FOR UPDATE", childId);
        if (replay(requestId, hash) != null) return forecast;
        ObjectNode resource = json.createObjectNode().put("resourceType", "ImmunizationRecommendation")
            .put("id", resourceId).put("date", java.time.OffsetDateTime.now().toString());
        resource.putObject("patient").put("reference", "Patient/" + child.fhirId());
        var entries = resource.putArray("recommendation");
        forecast.entries().forEach(dose -> {
            var entry = entries.addObject();
            entry.putArray("vaccineCode").addObject().put("text", dose.label() + " " + dose.dose());
            entry.putObject("forecastStatus").put("text", dose.status());
            if (dose.due() != null) {
                var criterion = entry.putArray("dateCriterion").addObject().put("value", dose.due().toString());
                criterion.putObject("code").put("text", "Due date");
            }
            if (dose.immunizationId() != null) entry.putArray("supportingImmunization").addObject()
                .put("reference", "Immunization/immunization-" + dose.immunizationId());
        });
        ObjectNode snapshot = json.valueToTree(forecast);
        fhir.attachRecord(resource, snapshot);
        fhir.commitRevision(requestId, actor.id(), child.clinic(), hash, "Published vaccine forecast", resource);
        if (index("vaccine-forecast", childId) == null) {
            remember("vaccine-forecast", childId, child.motherId(), child.clinic(), childId, null,
                "ImmunizationRecommendation", resourceId, child.fhirId(), requestId, hash, actor, "ops.vaccine.forecasted.v1", snapshot);
        } else {
            db.update("""
                INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id,fhir_resource_type,fhir_resource_id,subject_fhir_id)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """, requestId, "vaccine-forecast", childId, hash, "APPLIED", actor.id(), actor.role(), requestId,
                "ImmunizationRecommendation", resourceId, child.fhirId());
        }
        return forecast;
    }

    @Transactional
    ObjectNode reviseSection(String childId, String section, String recordId, ObjectNode input,
                             String requestId, ClinicalActorContext.Actor actor, boolean verify) {
        if (!actor.midwife() && !(verify && "DOCTOR".equals(actor.role())))
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical review access is required.");
        if (verify && !List.of("assessments", "dental").contains(section)) throw ApiProblem.absent();
        requireRequestId(requestId);
        Index child = requireIndex("child", childId);
        authorize(actor, child.motherId(), child.clinic());
        Section mapped = section(section);
        Index row = requireIndex(mapped.kind(), recordId);
        if (!childId.equals(row.linkId())) throw ApiProblem.absent();
        db.queryForList("SELECT id FROM clinical_index WHERE kind=? AND id=? FOR UPDATE", row.kind(), row.id());
        String reason = required(input, input.has("correctionReason") ? "correctionReason" : "reason");
        if (reason.length() > 500) throw ApiProblem.bad("The correction reason is too long.");
        String hash = hash(actor.id() + ":" + recordId + ":" + verify + ":" + input);
        if (replay(requestId, hash) != null) return document(row);
        ObjectNode current = document(row);
        int version = current.path("version").asInt(1);
        if (!input.path("version").isIntegralNumber() || input.path("version").asInt() != version)
            throw ApiProblem.conflict("The record changed. Reload before editing.");
        ObjectNode corrected = current.deepCopy();
        if (verify) {
            for (String field : List.of("followUp", "referral", "reviewRequired")) {
                if (input.hasNonNull(field)) corrected.set(field, input.get(field));
                else if (input.has(field)) corrected.remove(field);
            }
            if (corrected.hasNonNull("followUp")) {
                try { LocalDate.parse(corrected.path("followUp").asText()); }
                catch (java.time.format.DateTimeParseException ex) { throw ApiProblem.bad("Check the follow-up date."); }
            }
            if (corrected.hasNonNull("reviewRequired") && !corrected.path("reviewRequired").isBoolean())
                throw ApiProblem.bad("Set whether the assessment needs review.");
            if ("assessments".equals(section) && corrected.hasNonNull("referral") &&
                !List.of("NONE", "REFERRED", "COMPLETED").contains(corrected.path("referral").asText()))
                throw ApiProblem.bad("Check the referral status.");
            String verifier = actor.midwife() ? "phm" : "mo";
            corrected.put("status", "VERIFIED").put(verifier + "Verified", actor.name())
                .put(verifier + "VerifiedBy", actor.id()).put(verifier + "VerifiedAt", java.time.OffsetDateTime.now().toString());
        } else {
            ObjectNode merged = current.deepCopy();
            merged.setAll(input);
            if ("special-care".equals(section) && !input.has("correctionReason")) merged.set("reason", current.get("reason"));
            if ("assessments".equals(section)) {
                merged.set("kind", current.get("kind"));
                merged.set("slot", current.get("slot"));
            }
            ObjectNode changes = ChildRecordInput.validate(section, merged, document(child));
            for (String field : List.of("heightCm", "followUp", "referral", "nextDue", "nextClinic", "nextEducation", "supplementDate"))
                if (input.path(field).isNull()) corrected.remove(field);
            changes.remove("observer");
            corrected.setAll(changes);
            if (List.of("assessments", "dental").contains(section)) {
                corrected.remove(List.of("phmVerified", "phmVerifiedBy", "phmVerifiedAt", "moVerified", "moVerifiedBy", "moVerifiedAt"));
                corrected.put("status", "DRAFT");
            }
        }
        current.remove("history");
        corrected.withArray("history").addObject().put("at", java.time.OffsetDateTime.now().toString())
            .put("by", actor.name()).put("actorId", actor.id()).put("reason", reason).set("before", current);
        corrected.put("version", version + 1).put("lastCorrectionReason", reason);
        ObjectNode resource = fhir.section(row.fhirType(), row.fhirId(), row.subject(), corrected);
        fhir.attachRecord(resource, corrected);
        fhir.commitRevision(requestId, actor.id(), child.clinic(), hash, reason, resource);
        db.update("""
            INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id,fhir_resource_type,fhir_resource_id,subject_fhir_id)
            VALUES(?,?,?,?,?,?,?,?,?,?,?)
            """, requestId, row.kind(), recordId, hash, "APPLIED", actor.id(), actor.role(), requestId, row.fhirType(), row.fhirId(), row.subject());
        return corrected;
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> chdr(String childId, ClinicalActorContext.Actor actor) {
        Index child = requireIndex("child", childId);
        authorize(actor, child.motherId(), child.clinic());
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE subject_fhir_id=? AND kind LIKE 'chdr-%'",
            "child-" + childId).stream().map(this::readRecord).toList();
    }

    private ObjectNode createLinked(String kind, String fhirType, String prefix, Index parent, String linkId,
                                    String patientFhirId, ObjectNode input, String requestId,
                                    ClinicalActorContext.Actor actor, String eventType) {
        if (!actor.provider() && !actor.midwife() && !(actor.mother() && "assessment".equals(kind)))
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical care access is required.");
        requireRequestId(requestId);
        authorize(actor, parent.motherId(), parent.clinic());
        String id = idFor(kind, requestId);
        ObjectNode record = input.deepCopy().put("id", id).put("childId", linkId).put("version", 1);
        if ("assessment".equals(kind)) record.put("observer", actor.mother() ? "PARENT" : "PHM").put("status", "DRAFT");
        if ("postpartum".equals(kind)) record.put("pregnancyId", parent.id());
        String hash = hash(actor.id() + ":" + kind + ":" + linkId + ":" + input);
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return (ObjectNode) prior.get("data");
        String fhirId = prefix + id;
        guard(fhirType, fhirId, hash);
        ObjectNode resource = fhir.section(fhirType, fhirId, patientFhirId, record);
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), parent.clinic(), hash, resource);
        remember(kind, id, parent.motherId(), parent.clinic(), linkId, null, fhirType, fhirId, patientFhirId,
            requestId, hash, actor, eventType, record);
        return record;
    }

    private ObjectNode document(Index row) {
        ObjectNode data = fhir.recordOf(fhir.find(row.fhirType(), row.fhirId()));
        if (data == null) throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
        return data;
    }

    private Section section(String name) {
        return switch (name) {
            case "growth" -> new Section("growth", "Observation", "growth-");
            case "vaccinations" -> new Section("vaccine", "Immunization", "immunization-");
            case "visits" -> new Section("visit", "Encounter", "visit-");
            case "feeding" -> new Section("feeding", "QuestionnaireResponse", "feeding-");
            case "supplements" -> new Section("supplement", "MedicationDispense", "supplement-");
            case "assessments" -> new Section("assessment", "QuestionnaireResponse", "assessment-");
            case "dental" -> new Section("dental", "Encounter", "dental-");
            case "risks" -> new Section("risk", "Condition", "risk-");
            case "special-care" -> new Section("special", "Encounter", "special-");
            default -> throw ApiProblem.bad("Unknown child section.");
        };
    }

    private record Section(String kind, String fhirType, String prefix) {}

    private Map<String, Object> replay(String requestId, String hash) {
        List<Map<String, Object>> rows = db.queryForList(
            "SELECT kind,record_id,request_hash FROM clinical_command WHERE request_id=?", requestId);
        if (rows.isEmpty()) return null;
        if (!hash.equals(String.valueOf(rows.get(0).get("request_hash"))))
            throw ApiProblem.conflict("This Idempotency-Key was already used with a different request.");
        Index row = requireIndex(String.valueOf(rows.get(0).get("kind")), String.valueOf(rows.get(0).get("record_id")));
        return readRecord(row);
    }

    private void guard(String type, String fhirId, String hash) {
        ObjectNode current = fhir.find(type, fhirId);
        if (current != null && !hash.equals(fhir.commandHash(current)))
            throw ApiProblem.conflict("This Idempotency-Key was already used with a different request.");
    }

    private void remember(String kind, String id, String motherId, String clinic, String linkId, String opdKey,
                          String fhirType, String fhirId, String subject, String requestId, String hash,
                          ClinicalActorContext.Actor actor, String eventType, ObjectNode record) {
        db.update("""
            INSERT INTO clinical_index(kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id)
            VALUES(?,?,?,?,?,?,?,?)
            """, kind, id, motherId, clinic, linkId, fhirType, fhirId, subject);
        if (opdKey != null) db.update("INSERT INTO clinical_opd(opd_key,mother_id) VALUES(?,?)", opdKey, motherId);
        db.update("""
            INSERT INTO clinical_command(request_id,kind,record_id,request_hash,state,actor_user_id,actor_role,correlation_id,fhir_resource_type,fhir_resource_id,subject_fhir_id)
            VALUES(?,?,?,?,?,?,?,?,?,?,?)
            """, requestId, kind, id, hash, "APPLIED", actor.id(), actor.role(), requestId, fhirType, fhirId, subject);
        String payload = event(eventType, subject, id, clinic, record.path("name").asText(null)).toString();
        if (jsonb) {
            db.update("INSERT INTO clinical_outbox(event_id,partition_key,event_type,payload) VALUES(?,?,?,?::jsonb)",
                UUID.randomUUID(), subject, eventType, payload);
        } else {
            db.update("INSERT INTO clinical_outbox(event_id,partition_key,event_type,payload) VALUES(?,?,?,?)",
                UUID.randomUUID(), subject, eventType, payload);
        }
    }

    private Map<String, Object> readRecord(Index row) {
        ObjectNode resource = fhir.find(row.fhirType(), row.fhirId());
        ObjectNode data = fhir.recordOf(resource);
        if (data == null) throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
        if ("medication-request".equals(row.kind())) return medicationView(row, data);
        if (row.kind().startsWith("chdr-")) return chdrView(row, data);
        return response(row.kind(), row.id(), data, row.fhirType() + "/" + row.fhirId());
    }

    private static Map<String, Object> medicationView(Index row, ObjectNode data) {
        var view = new LinkedHashMap<String, Object>();
        view.put("kind", "MedicationRequest");
        view.put("id", row.id());
        view.put("fhir_resource_id", row.fhirId());
        view.put("subject_fhir_id", row.subject());
        view.put("pregnancy_id", row.linkId());
        view.put("status", "ACTIVE");
        view.put("payload", data);
        view.put("fhirReference", "MedicationRequest/" + row.fhirId());
        view.put("data", data);
        return view;
    }

    private static Map<String, Object> chdrView(Index row, ObjectNode data) {
        var view = new LinkedHashMap<String, Object>();
        view.put("id", row.id());
        view.put("fhir_resource_type", row.fhirType());
        view.put("fhir_resource_id", row.fhirId());
        view.put("subject_fhir_id", row.subject());
        view.put("payload", data);
        view.put("kind", row.fhirType());
        view.put("fhirReference", row.fhirType() + "/" + row.fhirId());
        view.put("data", data);
        return view;
    }

    private Index subject(String patientId) {
        String localId = patientId.replaceFirst("^(mother|child)-", "");
        String kind = patientId.startsWith("child-") ? "child" : "mother";
        Index row = index(kind, localId);
        if (row == null && patientId.startsWith("child-")) row = index("child", patientId);
        if (row == null) throw ApiProblem.absent();
        return row;
    }

    private List<Index> list(String kind, String linkId) {
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind=? AND link_id=?",
            kind, linkId);
    }

    private List<Index> rows(String sql, Object... args) {
        return db.query(sql, (rs, row) -> new Index(rs.getString("kind"), rs.getString("id"), rs.getString("mother_id"),
            rs.getString("clinic"), rs.getString("link_id"), rs.getString("fhir_resource_type"),
            rs.getString("fhir_resource_id"), rs.getString("subject_fhir_id")), args);
    }

    private Index requireIndex(String kind, String id) {
        Index row = index(kind, id);
        if (row == null) throw ApiProblem.absent();
        return row;
    }

    private Index index(String kind, String id) {
        List<Index> found = rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind=? AND id=?",
            kind, id);
        return found.isEmpty() ? null : found.get(0);
    }

    private void requireProvider(ClinicalActorContext.Actor actor) {
        if (!actor.provider() && !actor.admin()) throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical provider access is required.");
    }

    private void authorize(ClinicalActorContext.Actor actor, String motherId, String clinic) {
        if (actor.admin()) return;
        if (actor.mother() && actor.patientId() != null && actor.patientId().equals(motherId)) return;
        if ((actor.provider() || actor.midwife()) && clinic != null && clinic.equals(actor.clinic())) return;
        throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical record access is not authorized.");
    }

    private record Index(String kind, String id, String motherId, String clinic, String linkId,
                         String fhirType, String fhirId, String subject) {}

    private static Map<String, Object> response(String kind, String id, ObjectNode payload, String reference) {
        return Map.of("kind", kind, "id", id, "version", 1, "fhirReference", reference, "data", payload);
    }

    private static String required(ObjectNode input, String field) {
        String value = input.path(field).asText("").strip();
        if (value.isBlank()) throw ApiProblem.bad(field + " is required.");
        return value;
    }

    private static String nullable(ObjectNode input, String field) {
        return input.hasNonNull(field) && !input.path(field).asText().isBlank() ? input.path(field).asText() : null;
    }

    private static void requireRequestId(String requestId) {
        if (requestId == null || !requestId.matches("[A-Za-z0-9._-]{1,80}"))
            throw ApiProblem.bad("A valid Idempotency-Key is required.");
    }

    private static String idFor(String scope, String requestId) {
        return UUID.nameUUIDFromBytes((scope + ":" + requestId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private ObjectNode event(String type, String patient, String recordId, String clinic, String name) {
        var event = json.createObjectNode();
        event.put("eventId", UUID.randomUUID().toString()).put("eventType", type).put("schemaVersion", 1)
            .put("occurredAt", java.time.OffsetDateTime.now().toString())
            .put("fhirPatientId", patient).put("recordId", recordId);
        ObjectNode payload = event.putObject("payload");
        if (clinic != null) payload.put("clinic", clinic);
        if (name != null) payload.put("name", name);
        return event;
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private static boolean postgres(JdbcTemplate db) {
        try (Connection connection = db.getDataSource().getConnection()) {
            return connection.getMetaData().getDatabaseProductName().toLowerCase().contains("postgres");
        } catch (SQLException ex) {
            throw new IllegalStateException("Clinical database metadata is unavailable", ex);
        }
    }
}
