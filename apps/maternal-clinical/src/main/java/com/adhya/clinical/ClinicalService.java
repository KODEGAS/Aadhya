package com.adhya.clinical;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ClinicalService {
    private static final Set<String> OBSERVATION_UNITS = Set.of(
        "mm[Hg]", "Cel", "kg", "g", "cm", "[degF]", "/min", "%", "g/dL", "mg/dL", "mmol/L");
    private static final String LOINC_PATTERN = "\\d{1,7}-\\d";
    private static final Set<String> ULTRASOUND_TYPES = Set.of("dating", "anatomy", "growth", "doppler", "other");
    private static final Set<String> PRESENTATIONS = Set.of("cephalic", "breech", "transverse", "oblique");
    private static final Set<String> PLACENTA_POSITIONS = Set.of("anterior", "posterior", "fundal", "lateral", "low-lying", "previa");
    private final JdbcTemplate db;
    private final FhirAdapter fhir;
    private final ObjectMapper json;
    private final boolean jsonb;

    ClinicalService(JdbcTemplate db, FhirAdapter fhir, ObjectMapper json) {
        this.db = db;
        this.fhir = fhir;
        this.json = json;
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
        String lmp = requiredText(input, "lmp");
        LocalDate lmpDate = clinicalDate(lmp);
        if (lmpDate.isAfter(LocalDate.now())) throw ApiProblem.bad("LMP cannot be in the future.");

        LocalDate eddDate;
        if (input.has("edd") && input.path("edd").isTextual() && !input.path("edd").asText().isBlank()) {
            eddDate = clinicalDate(input.path("edd").asText().strip());
        } else if (input.has("edd") && !input.path("edd").isNull() && !input.path("edd").isTextual()) {
            throw ApiProblem.bad("EDD must be a date.");
        } else {
            eddDate = PregnancyMetrics.edd(lmpDate);
        }
        if (eddDate.isBefore(lmpDate)) throw ApiProblem.bad("EDD cannot be before LMP.");

        int gravida = requiredNonNegativeInteger(input, "gravida");
        int para = requiredNonNegativeInteger(input, "para");
        if (para > gravida) throw ApiProblem.bad("Para cannot be greater than gravida.");
        List<String> riskFactors = validateRiskFactors(input);

        String id = idFor("pregnancy", requestId);
        ObjectNode record = input.deepCopy()
            .put("id", id).put("motherId", motherId).put("status", "ACTIVE").put("clinic", mother.clinic())
            .put("lmp", lmpDate.toString()).put("edd", eddDate.toString())
            .put("gravida", gravida).put("para", para);
        record.remove("riskFactors");
        record.remove("gestationalAge");
        record.remove("trimester");
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String fhirId = "pregnancy-" + id;
        guard("EpisodeOfCare", fhirId, hash);
        List<String> riskFactorIds = new ArrayList<>();
        for (int i = 0; i < riskFactors.size(); i++) {
            String riskFactorId = "pregnancy-risk-" + id + "-" + i;
            riskFactorIds.add(riskFactorId);
            guard("Condition", riskFactorId, hash);
        }
        ObjectNode resource = fhir.pregnancy(id, motherId, lmpDate.toString(), eddDate.toString(), riskFactorIds);
        fhir.attachRecord(resource, record);
        ObjectNode[] fhirResources = new ObjectNode[1 + riskFactors.size()];
        fhirResources[0] = resource;
        for (int i = 0; i < riskFactors.size(); i++) {
            fhirResources[i + 1] = fhir.pregnancyRiskFactor(id, motherId, i, riskFactors.get(i));
        }
        fhir.commit(requestId, actor.id(), mother.clinic(), hash, fhirResources);
        remember("pregnancy", id, motherId, mother.clinic(), motherId, null, "EpisodeOfCare", fhirId, "mother-" + motherId,
            requestId, hash, actor, "clinical.pregnancy.created.v1", record);
        return pregnancyResponse("pregnancy", id, record.deepCopy(), riskFactors, "EpisodeOfCare/" + fhirId);
    }

    @Transactional(readOnly = true)
    Map<String, Object> getPregnancy(String id, ClinicalActorContext.Actor actor) {
        Index row = requireIndex("pregnancy", id);
        authorize(actor, row.motherId(), row.clinic());
        return readRecord(row);
    }

    @Transactional
    Map<String, Object> createObservation(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireRequestId(requestId);
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        if (!actor.provider() || pregnancy.clinic() == null || !pregnancy.clinic().equals(actor.clinic()))
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical record access is not authorized.");

        String code = observationText(input, "code", "loinc", true);
        if (!code.matches(LOINC_PATTERN)) throw ApiProblem.bad("code must be a valid LOINC code.");
        String display = observationText(input, "display", "type", false);
        String unit = requiredText(input, "unit");
        if (!OBSERVATION_UNITS.contains(unit)) throw ApiProblem.bad("unit must be an allowed UCUM unit.");
        BigDecimal value = observationValue(input);
        LocalDate date = clinicalDate(requiredText(input, "date"));
        if (date.isAfter(LocalDate.now())) throw ApiProblem.bad("Observation date cannot be in the future.");
        if (input.hasNonNull("abnormal") && !input.path("abnormal").isBoolean())
            throw ApiProblem.bad("abnormal must be a boolean.");
        boolean abnormal = input.path("abnormal").asBoolean(false);

        String id = idFor("observation", requestId);
        String encounterId = "encounter-" + id;
        ObjectNode record = input.deepCopy().put("id", id).put("pregnancyId", pregnancyId)
            .put("recordedBy", actor.name()).put("encounterId", encounterId)
            .put("code", code).put("loinc", code).put("unit", unit).put("date", date.toString());
        if (display != null) record.put("display", display).put("type", display);
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;
        String fhirId = "observation-" + id;
        guard("Encounter", encounterId, hash);
        guard("Observation", fhirId, hash);
        ObjectNode encounter = fhir.observationEncounter(id, pregnancy.motherId(), pregnancyId);
        ObjectNode resource = fhir.observation(id, pregnancy.motherId(), encounterId, code, display,
            value, unit, date, abnormal, actor.id());
        fhir.attachRecord(resource, record);
        fhir.commit(requestId, actor.id(), pregnancy.clinic(), hash, encounter, resource);
        remember("observation", id, pregnancy.motherId(), pregnancy.clinic(), pregnancyId, null, "Observation", fhirId,
            "mother-" + pregnancy.motherId(), requestId, hash, actor, "clinical.observation.recorded.v1", record);
        return response("observation", id, record, "Observation/" + fhirId);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> observations(String pregnancyId, ClinicalActorContext.Actor actor,
                                           int page, int size, String code) {
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        if (page < 0 || size < 1 || size > 50) throw ApiProblem.bad("page must be non-negative and size must be between 1 and 50.");
        String codeFilter = code == null || code.isBlank() ? null : code.strip();
        if (codeFilter != null && !codeFilter.matches(LOINC_PATTERN))
            throw ApiProblem.bad("code must be a valid LOINC code.");

        List<Map<String, Object>> matches = new ArrayList<>();
        for (Index row : list("observation", pregnancyId)) {
            ObjectNode resource = fhir.find(row.fhirType(), row.fhirId());
            ObjectNode data = fhir.recordOf(resource);
            if (data == null) throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
            if (codeFilter == null || hasLoincCode(resource, codeFilter))
                matches.add(response(row.kind(), row.id(), data, row.fhirType() + "/" + row.fhirId()));
        }
        long offset = (long) page * size;
        if (offset >= matches.size()) return List.of();
        return matches.stream().skip(offset).limit(size).toList();
    }

    @Transactional
    Map<String, Object> createUltrasound(String pregnancyId, ObjectNode input, String requestId, ClinicalActorContext.Actor actor) {
        requireRequestId(requestId);
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        if (!actor.provider() || pregnancy.clinic() == null || !pregnancy.clinic().equals(actor.clinic()))
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Clinical record access is not authorized.");

        String type = requiredText(input, "type");
        if (!ULTRASOUND_TYPES.contains(type)) throw ApiProblem.bad("type must be dating, anatomy, growth, doppler, or other.");
        LocalDate date = clinicalDate(requiredText(input, "date"));
        if (date.isAfter(LocalDate.now())) throw ApiProblem.bad("Ultrasound date cannot be in the future.");

        var measurements = json.createArrayNode();
        Map<String, BigDecimal> quantities = new LinkedHashMap<>();
        Map<String, String> strings = new LinkedHashMap<>();

        if (input.hasNonNull("fhr")) {
            BigDecimal fhr = observationValue(input, "fhr");
            if (fhr.compareTo(new BigDecimal("50")) < 0 || fhr.compareTo(new BigDecimal("250")) > 0)
                throw ApiProblem.bad("fhr must be between 50 and 250 bpm.");
            quantities.put("fhr", fhr);
            measurements.addObject().put("key", "fhr").put("text", "Fetal heart rate").put("unit", "/min");
        }
        if (input.hasNonNull("efw")) {
            BigDecimal efw = observationValue(input, "efw");
            if (efw.compareTo(new BigDecimal("50")) < 0 || efw.compareTo(new BigDecimal("6000")) > 0)
                throw ApiProblem.bad("efw must be between 50 and 6000 grams.");
            quantities.put("efw", efw);
            measurements.addObject().put("key", "efw").put("text", "Estimated fetal weight").put("unit", "g");
        }
        if (input.hasNonNull("presentation")) {
            String presentation = requiredText(input, "presentation");
            if (!PRESENTATIONS.contains(presentation))
                throw ApiProblem.bad("presentation must be cephalic, breech, transverse, or oblique.");
            strings.put("presentation", presentation);
            measurements.addObject().put("key", "presentation").put("text", "Fetal presentation");
        }
        if (input.hasNonNull("placenta")) {
            String placenta = requiredText(input, "placenta");
            if (!PLACENTA_POSITIONS.contains(placenta))
                throw ApiProblem.bad("placenta must be anterior, posterior, fundal, lateral, low-lying, or previa.");
            strings.put("placenta", placenta);
            measurements.addObject().put("key", "placenta").put("text", "Placenta position");
        }
        if (input.hasNonNull("afi")) {
            BigDecimal afi = observationValue(input, "afi");
            if (afi.compareTo(BigDecimal.ZERO) < 0 || afi.compareTo(new BigDecimal("40")) > 0)
                throw ApiProblem.bad("afi must be between 0 and 40 cm.");
            quantities.put("afi", afi);
            measurements.addObject().put("key", "afi").put("text", "Amniotic fluid index").put("unit", "cm");
        }

        String findings = null;
        if (input.hasNonNull("findings")) {
            if (!input.path("findings").isTextual()) throw ApiProblem.bad("findings must be text.");
            findings = input.path("findings").asText().strip();
            if (findings.length() > 2000) throw ApiProblem.bad("findings cannot exceed 2000 characters.");
            if (findings.isBlank()) findings = null;
        }
        if (findings == null && measurements.isEmpty())
            throw ApiProblem.bad("At least one finding or measurement is required.");

        String id = idFor("ultrasound", requestId);
        String encounterId = "encounter-" + id;
        ObjectNode record = input.deepCopy().put("id", id).put("pregnancyId", pregnancyId)
            .put("sonographer", actor.name()).put("encounterId", encounterId)
            .put("date", date.toString()).put("type", type);
        record.set("measurements", measurements);
        if (findings == null) record.remove("findings");
        else record.put("findings", findings);
        String hash = hash(input.toString());
        Map<String, Object> prior = replay(requestId, hash);
        if (prior != null) return prior;

        String fhirId = "ultrasound-" + id;
        guard("Encounter", encounterId, hash);
        guard("DiagnosticReport", fhirId, hash);
        for (JsonNode measurement : measurements) {
            String key = measurement.path("key").asText();
            guard("Observation", "ultrasound-" + id + "-" + key, hash);
        }

        ObjectNode encounter = fhir.ultrasoundEncounter(id, pregnancy.motherId(), pregnancyId);
        ObjectNode resource = fhir.ultrasound(id, pregnancy.motherId(), pregnancyId, encounterId, actor.id(), record);
        fhir.attachRecord(resource, record);

        ArrayList<ObjectNode> transactionResources = new ArrayList<>();
        transactionResources.add(encounter);
        transactionResources.add(resource);
        for (JsonNode node : measurements) {
            ObjectNode measurement = (ObjectNode) node;
            String key = measurement.path("key").asText();
            String text = measurement.path("text").asText();
            BigDecimal quantity = quantities.get(key);
            String unit = measurement.path("unit").asText();
            String stringValue = strings.get(key);
            ObjectNode observation = fhir.ultrasoundMeasurement(id, pregnancy.motherId(), encounterId,
                actor.id(), date.toString(), key, text, quantity, unit, stringValue);
            fhir.attachRecord(observation, record);
            transactionResources.add(observation);
        }
        fhir.commit(requestId, actor.id(), pregnancy.clinic(), hash,
            transactionResources.toArray(new ObjectNode[0]));
        remember("ultrasound", id, pregnancy.motherId(), pregnancy.clinic(), pregnancyId, null, "DiagnosticReport", fhirId,
            "mother-" + pregnancy.motherId(), requestId, hash, actor, "clinical.ultrasound.recorded.v1", record);
        return response("ultrasound", id, record, "DiagnosticReport/" + fhirId);
    }

    @Transactional(readOnly = true)
    List<Map<String, Object>> ultrasounds(String pregnancyId, ClinicalActorContext.Actor actor, int page, int size) {
        Index pregnancy = requireIndex("pregnancy", pregnancyId);
        authorize(actor, pregnancy.motherId(), pregnancy.clinic());
        if (page < 0 || size < 1 || size > 50)
            throw ApiProblem.bad("page must be non-negative and size must be between 1 and 50.");
        List<Index> rows = list("ultrasound", pregnancyId);
        long offset = (long) page * size;
        if (offset >= rows.size()) return List.of();
        return rows.stream().skip(offset).limit(size).map(this::readRecord).toList();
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
            .put("regNo", "DELIVERY-" + pregnancyId).put("clinic", pregnancy.clinic());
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
        ObjectNode record = input.deepCopy().put("id", id);
        String hash = hash(input.toString());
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
    List<Map<String, Object>> chdr(String childId, ClinicalActorContext.Actor actor) {
        Index child = requireIndex("child", childId);
        authorize(actor, child.motherId(), child.clinic());
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE subject_fhir_id=? AND kind LIKE 'chdr-%'",
            "child-" + childId).stream().map(this::readRecord).toList();
    }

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
        if ("pregnancy".equals(row.kind())) {
            List<String> riskFactors = riskFactorsFromFhir(resource);
            return pregnancyResponse(row.kind(), row.id(), data.deepCopy(), riskFactors,
                row.fhirType() + "/" + row.fhirId());
        }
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
        return rows("SELECT kind,id,mother_id,clinic,link_id,fhir_resource_type,fhir_resource_id,subject_fhir_id FROM clinical_index WHERE kind=? AND link_id=? ORDER BY id",
            kind, linkId);
    }

    private static boolean hasLoincCode(ObjectNode resource, String requested) {
        for (JsonNode coding : resource.path("code").path("coding")) {
            if ("http://loinc.org".equals(coding.path("system").asText())
                && requested.equals(coding.path("code").asText())) return true;
        }
        return false;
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

    private Map<String, Object> pregnancyResponse(String kind, String id, ObjectNode payload,
                                                   List<String> riskFactors, String reference) {
        payload.remove("gestationalAge");
        payload.remove("gestationalAgeText");
        payload.remove("gestationalAgeWeeks");
        payload.remove("gestationalAgeDays");
        payload.remove("trimester");
        payload.remove("riskFactors");

        LocalDate lmp = payload.has("lmp")
            ? clinicalDate(payload.path("lmp").asText()) : null;
        if (lmp != null) {
            PregnancyMetrics metrics = PregnancyMetrics.calculate(lmp, LocalDate.now());
            payload.putObject("gestationalAge")
                .put("weeks", metrics.weeks())
                .put("days", metrics.days())
                .put("text", metrics.weeks() + " weeks " + metrics.days() + " days");
            payload.put("gestationalAgeText", metrics.weeks() + " weeks " + metrics.days() + " days");
            payload.put("gestationalAgeWeeks", metrics.weeks());
            payload.put("gestationalAgeDays", metrics.days());
            payload.put("trimester", metrics.trimester());
        }
        var risks = payload.putArray("riskFactors");
        for (String riskFactor : riskFactors) risks.add(riskFactor);

        var view = new LinkedHashMap<String, Object>();
        view.put("kind", kind);
        view.put("id", id);
        view.put("version", 1);
        view.put("fhirReference", reference);
        view.put("data", payload);
        return view;
    }

    private List<String> riskFactorsFromFhir(ObjectNode episode) {
        if (episode == null) return List.of();
        List<String> riskFactors = new ArrayList<>();
        for (JsonNode diagnosis : episode.path("diagnosis")) {
            String reference = diagnosis.path("condition").path("reference").asText("");
            if (!reference.startsWith("Condition/")) continue;
            ObjectNode condition = fhir.find("Condition", reference.substring("Condition/".length()));
            if (condition == null) continue;
            String riskFactor = condition.path("code").path("text").asText("").strip();
            if (!riskFactor.isBlank()) riskFactors.add(riskFactor);
        }
        return riskFactors;
    }

    private static String required(ObjectNode input, String field) {
        String value = input.path(field).asText("").strip();
        if (value.isBlank()) throw ApiProblem.bad(field + " is required.");
        return value;
    }

    private static String requiredText(ObjectNode input, String field) {
        if (!input.has(field) || !input.path(field).isTextual())
            throw ApiProblem.bad(field + " is required.");
        String value = input.path(field).asText().strip();
        if (value.isBlank()) throw ApiProblem.bad(field + " is required.");
        return value;
    }

    private static String observationText(ObjectNode input, String field, String legacyField, boolean required) {
        String value = optionalText(input, field);
        if (value == null) value = optionalText(input, legacyField);
        if (required && value == null) throw ApiProblem.bad(field + " is required.");
        return value;
    }

    private static String optionalText(ObjectNode input, String field) {
        if (!input.hasNonNull(field)) return null;
        if (!input.path(field).isTextual()) throw ApiProblem.bad(field + " must be text.");
        String value = input.path(field).asText().strip();
        return value.isBlank() ? null : value;
    }

    private static BigDecimal observationValue(ObjectNode input) {
        if (!input.hasNonNull("value")) throw ApiProblem.bad("value is required.");
        JsonNode node = input.path("value");
        if (!node.isNumber() && !node.isTextual()) throw ApiProblem.bad("value must be a number.");
        try {
            return new BigDecimal(node.asText().strip());
        } catch (NumberFormatException ex) {
            throw ApiProblem.bad("value must be a number.");
        }
    }

    private static BigDecimal observationValue(ObjectNode input, String field) {
        JsonNode node = input.path(field);
        if (!node.isNumber()) throw ApiProblem.bad(field + " must be a number.");
        try {
            return new BigDecimal(node.asText().strip());
        } catch (NumberFormatException ex) {
            throw ApiProblem.bad(field + " must be a number.");
        }
    }

    private static int requiredNonNegativeInteger(ObjectNode input, String field) {
        if (!input.has(field) || !input.path(field).isIntegralNumber())
            throw ApiProblem.bad(field + " must be a whole number.");
        long value = input.path(field).longValue();
        if (value < 0 || value > Integer.MAX_VALUE)
            throw ApiProblem.bad(field + " must be a non-negative whole number.");
        return (int) value;
    }

    private static List<String> validateRiskFactors(ObjectNode input) {
        if (!input.has("riskFactors") || input.path("riskFactors").isNull())
            return List.of();
        if (!input.path("riskFactors").isArray())
            throw ApiProblem.bad("riskFactors must be a list.");
        if (input.path("riskFactors").size() > 10)
            throw ApiProblem.bad("riskFactors cannot contain more than 10 items.");
        List<String> result = new ArrayList<>();
        for (JsonNode item : input.path("riskFactors")) {
            if (!item.isTextual()) throw ApiProblem.bad("Each risk factor must be text.");
            String value = item.asText().strip();
            if (value.isBlank()) throw ApiProblem.bad("Risk factors cannot be blank.");
            if (value.length() > 100)
                throw ApiProblem.bad("Risk factors must be no more than 100 characters.");
            result.add(value);
        }
        return result;
    }

    private static String nullable(ObjectNode input, String field) {
        return input.hasNonNull(field) && !input.path(field).asText().isBlank() ? input.path(field).asText() : null;
    }

    private static LocalDate clinicalDate(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw ApiProblem.bad("A valid ISO date is required.");
        }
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
