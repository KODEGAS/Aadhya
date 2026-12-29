package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

@Component
class FhirAdapter {
    static final String SYSTEM = "https://example.test/adhya/";
    static final String RECORD = SYSTEM + "record";
    static final String COMMAND_HASH = SYSTEM + "command-hash";
    static final String IAM_USER = "urn:adhya:iam:user";
    private final FhirStore store;
    private final ObjectMapper mapper;

    FhirAdapter(FhirStore store, ObjectMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    void attachRecord(ObjectNode resource, ObjectNode record) {
        resource.withArray("extension").addObject().put("url", RECORD).put("valueString", record.toString());
    }

    ObjectNode recordOf(ObjectNode resource) {
        if (resource == null) return null;
        for (JsonNode extension : resource.path("extension")) {
            if (RECORD.equals(extension.path("url").asText()) && extension.hasNonNull("valueString")) {
                try { return (ObjectNode) mapper.readTree(extension.path("valueString").asText()); }
                catch (java.io.IOException ex) { throw new IllegalStateException("Stored FHIR record is invalid", ex); }
            }
        }
        return null;
    }

    String commandHash(ObjectNode resource) {
        if (resource == null) return "";
        for (JsonNode extension : resource.path("extension"))
            if (COMMAND_HASH.equals(extension.path("url").asText())) return extension.path("valueString").asText("");
        return "";
    }

    void commit(String commandId, String actorId, String clinic, String hash, ObjectNode... resources) {
        var batch = mapper.createArrayNode();
        for (ObjectNode resource : resources) {
            stamp(resource, commandId, clinic, hash);
            batch.add(resource);
            batch.add(provenanceFor(resource, actorId, commandId));
        }
        store.transaction(batch);
    }

    ObjectNode find(String type, String id) { return store.read(type, id); }

    private void stamp(ObjectNode resource, String commandId, String clinic, String hash) {
        ObjectNode meta = resource.with("meta");
        meta.put("source", "urn:adhya:maternal-clinical:" + commandId);
        if (clinic != null && !clinic.isBlank()) {
            meta.withArray("tag").addObject().put("system", SYSTEM + "clinic").put("code", clinic);
        }
        resource.withArray("extension").addObject().put("url", COMMAND_HASH).put("valueString", hash);
    }

    private ObjectNode provenanceFor(ObjectNode target, String actorId, String commandId) {
        var resource = mapper.createObjectNode().put("resourceType", "Provenance")
            .put("id", "provenance-" + target.path("id").asText())
            .put("recorded", java.time.OffsetDateTime.now().toString());
        resource.putArray("target").addObject()
            .put("reference", target.path("resourceType").asText() + "/" + target.path("id").asText());
        resource.putArray("agent").addObject().putObject("who").putObject("identifier")
            .put("system", IAM_USER).put("value", actorId);
        resource.putArray("entity").addObject().put("role", "source").putObject("what")
            .put("reference", "urn:adhya:maternal-clinical:" + commandId);
        resource.putObject("meta").put("source", "urn:adhya:maternal-clinical:" + commandId);
        return resource;
    }

    ObjectNode patient(String id, String name, String dob, String opd) {
        var resource = mapper.createObjectNode().put("resourceType", "Patient").put("id", "mother-" + id);
        resource.putArray("name").addObject().put("text", name);
        resource.put("birthDate", dob);
        resource.putArray("identifier").addObject().put("system", SYSTEM + "opd").put("value", opd);
        return resource;
    }

    ObjectNode pregnancy(String id, String patientId, String lmp) {
        return pregnancy(id, patientId, lmp, PregnancyMetrics.edd(LocalDate.parse(lmp)).toString(), java.util.List.of());
    }

    ObjectNode pregnancy(String id, String patientId, String lmp, String edd,
                         java.util.List<String> riskFactorIds) {
        var resource = mapper.createObjectNode().put("resourceType", "EpisodeOfCare")
            .put("id", "pregnancy-" + id).put("status", "active");
        resource.putObject("patient").put("reference", "Patient/mother-" + patientId);
        resource.putObject("period").put("start", lmp).put("end", edd);
        if (!riskFactorIds.isEmpty()) {
            var diagnosis = resource.putArray("diagnosis");
            for (String riskFactorId : riskFactorIds) {
                var item = diagnosis.addObject();
                item.putObject("role").put("text", "Pregnancy risk factor")
                    .putArray("coding").addObject()
                    .put("system", SYSTEM + "pregnancy-diagnosis-role")
                    .put("code", "risk-factor").put("display", "Pregnancy risk factor");
                item.putObject("condition").put("reference", "Condition/" + riskFactorId);
            }
        }
        return resource;
    }

    ObjectNode pregnancyRiskFactor(String pregnancyId, String patientId, int index, String riskFactor) {
        var resource = mapper.createObjectNode().put("resourceType", "Condition")
            .put("id", "pregnancy-risk-" + pregnancyId + "-" + index)
            .put("recordedDate", java.time.OffsetDateTime.now().toString());
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("clinicalStatus").putArray("coding").addObject()
            .put("system", "http://terminology.hl7.org/CodeSystem/condition-clinical")
            .put("code", "active");
        resource.putObject("code").put("text", riskFactor)
            .putArray("coding").addObject().put("system", SYSTEM + "pregnancy-risk-factor")
            .put("code", "risk-" + index).put("display", riskFactor);
        resource.putArray("category").addObject().put("text", "Pregnancy risk factor");
        return resource;
    }

    ObjectNode observationEncounter(String id, String patientId, String pregnancyId) {
        var resource = mapper.createObjectNode().put("resourceType", "Encounter")
            .put("id", "encounter-" + id).put("status", "finished");
        resource.putObject("class").put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode")
            .put("code", "AMB");
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putArray("episodeOfCare").addObject()
            .put("reference", "EpisodeOfCare/pregnancy-" + pregnancyId);
        return resource;
    }

    ObjectNode observation(String id, String patientId, String encounterId, String codeText,
                           String display, java.math.BigDecimal value, String unit,
                           LocalDate date, boolean abnormal, String actorId) {
        var resource = mapper.createObjectNode().put("resourceType", "Observation")
            .put("id", "observation-" + id).put("status", "final")
            .put("effectiveDateTime", date.toString());
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("encounter").put("reference", "Encounter/" + encounterId);
        var concept = resource.putObject("code");
        var coding = concept.putArray("coding").addObject()
            .put("system", "http://loinc.org").put("code", codeText);
        if (display != null) {
            coding.put("display", display);
            concept.put("text", display);
        }
        resource.putObject("valueQuantity").put("value", value).put("unit", unit)
            .put("system", "http://unitsofmeasure.org").put("code", unit);
        resource.putArray("performer").addObject().putObject("identifier")
            .put("system", IAM_USER).put("value", actorId);
        if (abnormal) {
            resource.putArray("interpretation").addObject().putArray("coding").addObject()
                .put("system", "http://terminology.hl7.org/CodeSystem/v3-ObservationInterpretation")
                .put("code", "A").put("display", "Abnormal");
        }
        return resource;
    }

    ObjectNode ultrasound(String id, String patientId, String pregnancyId, ObjectNode input) {
        return ultrasound(id, patientId, pregnancyId, "encounter-" + id, "", input);
    }

    ObjectNode ultrasound(String id, String patientId, String pregnancyId, String encounterId,
                          String actorId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "DiagnosticReport")
            .put("id", "ultrasound-" + id).put("status", "final")
            .put("effectiveDateTime", input.path("date").asText());
        if (input.hasNonNull("findings") && !input.path("findings").asText().isBlank())
            resource.put("conclusion", input.path("findings").asText());
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("encounter").put("reference", "Encounter/" + encounterId);
        resource.putArray("category").addObject().putArray("coding").addObject()
            .put("system", "http://terminology.hl7.org/CodeSystem/v2-0074")
            .put("code", "US").put("display", "Diagnostic Ultrasound");
        resource.putObject("code").put("text", "Obstetric ultrasound");
        if (actorId != null && !actorId.isBlank()) {
            resource.putArray("performer").addObject().putObject("actor").putObject("identifier")
                .put("system", IAM_USER).put("value", actorId);
        }
        var result = resource.putArray("result");
        for (JsonNode measurement : input.path("measurements").isArray()
            ? input.path("measurements") : mapper.createArrayNode()) {
            result.addObject().put("reference", "Observation/"
                + "ultrasound-" + id + "-" + measurement.path("key").asText());
        }
        return resource;
    }

    ObjectNode ultrasoundEncounter(String id, String patientId, String pregnancyId) {
        var resource = mapper.createObjectNode().put("resourceType", "Encounter")
            .put("id", "encounter-" + id).put("status", "finished");
        resource.putObject("class").put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode")
            .put("code", "AMB");
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putArray("episodeOfCare").addObject()
            .put("reference", "EpisodeOfCare/pregnancy-" + pregnancyId);
        return resource;
    }

    ObjectNode ultrasoundMeasurement(String ultrasoundId, String patientId, String encounterId,
                                     String actorId, String date, String key, String text,
                                     java.math.BigDecimal quantity, String unit,
                                     String stringValue) {
        var resource = mapper.createObjectNode().put("resourceType", "Observation")
            .put("id", "ultrasound-" + ultrasoundId + "-" + key).put("status", "final")
            .put("effectiveDateTime", date);
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("encounter").put("reference", "Encounter/" + encounterId);
        resource.putObject("code").put("text", text);
        if (quantity != null) {
            resource.putObject("valueQuantity").put("value", quantity).put("unit", unit)
                .put("system", "http://unitsofmeasure.org").put("code", unit);
        } else {
            resource.put("valueString", stringValue);
        }
        if (actorId != null && !actorId.isBlank()) {
            resource.putArray("performer").addObject().putObject("identifier")
                .put("system", IAM_USER).put("value", actorId);
        }
        return resource;
    }

    ObjectNode child(String id, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "Patient").put("id", "child-" + id);
        resource.putArray("name").addObject().put("text", input.path("name").asText("Newborn"));
        resource.put("birthDate", input.path("dob").asText());
        resource.put("gender", "M".equals(input.path("sex").asText()) ? "male" : "female");
        resource.putArray("identifier").addObject().put("system", SYSTEM + "chdr")
            .put("value", input.path("regNo").asText("CHDR-" + id));
        return resource;
    }

    ObjectNode delivery(String id, String patientId, String pregnancyId, ObjectNode input, String childId) {
        var resource = mapper.createObjectNode().put("resourceType", "Encounter")
            .put("id", "delivery-" + id).put("status", "finished");
        resource.putObject("class").put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode").put("code", "IMP");
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("period").put("start", input.path("date").asText());
        resource.putArray("type").addObject().put("text", "Delivery");
        resource.putArray("partOf").addObject().put("reference", "EpisodeOfCare/pregnancy-" + pregnancyId);
        resource.putArray("extension").addObject().put("url", SYSTEM + "newborn")
            .putObject("valueReference").put("reference", "Patient/child-" + childId);
        return resource;
    }

    ObjectNode medicationRequest(String id, String patientId, String actorId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "MedicationRequest")
            .put("id", "medication-request-" + id).put("status", "active").put("intent", "order");
        resource.putObject("subject").put("reference", "Patient/" + patientId);
        resource.putObject("requester").put("reference", "Practitioner/" + actorId);
        resource.put("authoredOn", java.time.OffsetDateTime.now().toString());
        resource.putObject("medicationCodeableConcept").put("text", input.path("medication").asText("Synthetic medication"));
        resource.putObject("dosageInstruction").put("text", input.path("dosage").asText("As directed by clinician"));
        return resource;
    }

    ObjectNode questionnaireResponse(String id, String patientId, String actorId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "QuestionnaireResponse")
            .put("id", "questionnaire-response-" + id).put("status", "completed")
            .put("authored", java.time.OffsetDateTime.now().toString());
        resource.putObject("subject").put("reference", "Patient/" + patientId);
        resource.putObject("author").put("reference", "Practitioner/" + actorId);
        resource.putObject("questionnaire").put("reference", input.path("questionnaire").asText("Questionnaire/synthetic-chdr-v1"));
        if (input.has("items")) resource.set("item", input.path("items"));
        return resource;
    }

    ObjectNode childObservation(String id, String patientId, String actorId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "Observation")
            .put("id", "child-observation-" + id).put("status", "final")
            .put("effectiveDateTime", input.path("date").asText());
        resource.putObject("subject").put("reference", "Patient/" + patientId);
        resource.putArray("performer").addObject().put("reference", "Practitioner/" + actorId);
        resource.putObject("code").put("text", input.path("type").asText("Child health observation"));
        resource.set("valueQuantity", input.path("value"));
        return resource;
    }

    ObjectNode immunization(String id, String patientId, String actorId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "Immunization")
            .put("id", "immunization-" + id).put("status", "completed")
            .put("occurrenceDateTime", input.path("date").asText());
        resource.putObject("patient").put("reference", "Patient/" + patientId);
        resource.putArray("performer").addObject().putObject("actor").put("reference", "Practitioner/" + actorId);
        resource.putObject("vaccineCode").put("text", input.path("vaccine").asText("Synthetic vaccine"));
        return resource;
    }

}
