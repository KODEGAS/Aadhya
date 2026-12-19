package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

@Component
class FhirAdapter {
    static final String SYSTEM = "https://example.test/adhya/";
    static final String RECORD = SYSTEM + "record";
    static final String COMMAND_HASH = SYSTEM + "command-hash";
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
        resource.putArray("agent").addObject().putObject("who").put("reference", "Practitioner/" + actorId);
        resource.putArray("entity").addObject().put("role", "source").putObject("what")
            .put("reference", "urn:adhya:maternal-clinical:" + commandId);
        resource.putObject("meta").put("source", "urn:adhya:maternal-clinical:" + commandId);
        return resource;
    }

    ObjectNode patient(String id, String name, String dob, String opd, String district,
                       String clinicId, String midwifeIamId) {
        var resource = mapper.createObjectNode().put("resourceType", "Patient").put("id", "mother-" + id);
        resource.putArray("name").addObject().put("text", name);
        resource.put("birthDate", dob);
        resource.putArray("identifier").addObject().put("system", SYSTEM + "opd").put("value", opd);
        resource.putArray("address").addObject().put("district", district);
        resource.putObject("managingOrganization").putObject("identifier")
            .put("system", SYSTEM + "clinic").put("value", clinicId);
        if (midwifeIamId != null) {
            resource.putArray("generalPractitioner").addObject().putObject("identifier")
                .put("system", SYSTEM + "iam-user").put("value", midwifeIamId);
        }
        return resource;
    }

    ObjectNode bloodGroupObservation(String id, String bloodGroup) {
        var resource = mapper.createObjectNode().put("resourceType", "Observation")
            .put("id", "blood-group-" + id).put("status", "final");
        resource.putObject("subject").put("reference", "Patient/mother-" + id);
        resource.putObject("code").put("text", "ABO and Rh group")
            .putArray("coding").addObject()
            .put("system", "http://loinc.org")
            .put("code", "882-1")
            .put("display", "ABO and Rh group [Type] in Blood");
        resource.putObject("valueCodeableConcept").put("text", bloodGroup);
        return resource;
    }

    ObjectNode pregnancy(String id, String patientId, String lmp) {
        var resource = mapper.createObjectNode().put("resourceType", "EpisodeOfCare")
            .put("id", "pregnancy-" + id).put("status", "active");
        resource.putObject("patient").put("reference", "Patient/mother-" + patientId);
        resource.putObject("period").put("start", lmp);
        return resource;
    }

    ObjectNode observation(String id, String patientId, String pregnancyId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "Observation")
            .put("id", "observation-" + id).put("status", "final")
            .put("effectiveDateTime", input.path("date").asText());
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("focus").put("reference", "EpisodeOfCare/pregnancy-" + pregnancyId);
        var code = resource.putObject("code").put("text", input.path("type").asText("Clinical observation"));
        if (input.hasNonNull("loinc") && !input.path("loinc").asText().isBlank())
            code.putArray("coding").addObject().put("system", "http://loinc.org").put("code", input.path("loinc").asText());
        resource.put("valueString", input.path("value").asText() + " " + input.path("unit").asText());
        return resource;
    }

    ObjectNode ultrasound(String id, String patientId, String pregnancyId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "DiagnosticReport")
            .put("id", "ultrasound-" + id).put("status", "final")
            .put("effectiveDateTime", input.path("date").asText())
            .put("conclusion", input.path("findings").asText("Synthetic ultrasound report"));
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("code").put("text", input.path("type").asText("Ultrasound"));
        resource.putArray("extension").addObject().put("url", SYSTEM + "pregnancy")
            .putObject("valueReference").put("reference", "EpisodeOfCare/pregnancy-" + pregnancyId);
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

    ObjectNode postpartumVisit(String id, String patientId, String pregnancyId, ObjectNode input) {
        var resource = mapper.createObjectNode().put("resourceType", "Encounter")
            .put("id", "postpartum-visit-" + id).put("status", "finished");
        resource.putObject("class").put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode").put("code", "AMB");
        resource.putObject("subject").put("reference", "Patient/mother-" + patientId);
        resource.putObject("period").put("start", input.path("date").asText());
        resource.putArray("type").addObject().put("text", "Postpartum visit");
        resource.putArray("episodeOfCare").addObject().put("reference", "EpisodeOfCare/pregnancy-" + pregnancyId);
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
