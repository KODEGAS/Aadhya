package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class CareOpsFhirAdapter {
    static final String SYSTEM = "https://example.test/adhya/";
    static final String COMMAND_HASH = SYSTEM + "command-hash";
    private final OpsFhirStore store;
    private final ObjectMapper json;

    CareOpsFhirAdapter(OpsFhirStore store, ObjectMapper json) {
        this.store = store;
        this.json = json;
    }

    ObjectNode requirePatient(String patientId) {
        if (!patientId.matches("[A-Za-z0-9.-]{1,64}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FHIR patient reference.");
        ObjectNode patient = store.read("Patient", patientId);
        if (patient == null)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The FHIR patient subject does not exist.");
        return patient;
    }

    String clinic(ObjectNode patient) {
        for (JsonNode tag : patient.path("meta").path("tag"))
            if ((SYSTEM + "clinic").equals(tag.path("system").asText())) return tag.path("code").asText();
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The patient is not assigned to this care team.");
    }

    ObjectNode requirePrescription(String requestId, String patient) {
        if (!requestId.matches("[A-Za-z0-9.-]{1,64}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid prescription reference.");
        ObjectNode prescription = store.read("MedicationRequest", requestId);
        if (prescription == null || !("Patient/" + patient).equals(prescription.path("subject").path("reference").asText()))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The prescription does not match this patient.");
        return prescription;
    }

    ObjectNode read(String type, String id) { return store.read(type, id); }

    String commandHash(ObjectNode resource) {
        if (resource == null) return "";
        for (JsonNode extension : resource.path("extension"))
            if (COMMAND_HASH.equals(extension.path("url").asText())) return extension.path("valueString").asText("");
        return "";
    }

    void commit(String commandId, String actorId, String clinic, String hash, ObjectNode resource) {
        commit(commandId, actorId, clinic, hash, null, resource);
    }

    void commitRevision(String commandId, String actorId, String clinic, String hash, String reason, ObjectNode resource) {
        commit(commandId, actorId, clinic, hash, reason, resource);
    }

    private void commit(String commandId, String actorId, String clinic, String hash, String reason, ObjectNode resource) {
        stamp(resource, commandId, clinic, hash);
        String provenanceId = reason == null
            ? provenanceId(resource.path("id").asText())
            : "provenance-" + UUID.nameUUIDFromBytes((resource.path("id").asText() + ":" + commandId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var batch = json.createArrayNode().add(resource).add(provenanceFor(resource, actorId, commandId, provenanceId, reason));
        store.transaction(batch);
    }

    ObjectNode appointment(String id, String patientId, String clinic, String startsAt, String endsAt, String reason, String status) {
        var resource = json.createObjectNode().put("resourceType", "Appointment").put("id", id).put("status", status);
        var participants = resource.putArray("participant");
        participants.addObject().put("status", "accepted").putObject("actor").put("reference", "Patient/" + patientId);
        resource.put("start", startsAt);
        resource.put("end", endsAt);
        resource.put("description", reason == null ? "Synthetic appointment" : reason);
        if (clinic != null && !clinic.isBlank()) resource.putArray("extension").addObject()
            .put("url", SYSTEM + "clinic").put("valueString", clinic);
        return resource;
    }

    ObjectNode dispense(String id, String patientId, String requestId, String handedOver, ObjectNode prescription) {
        var resource = json.createObjectNode().put("resourceType", "MedicationDispense").put("id", id).put("status", "completed");
        resource.putObject("subject").put("reference", "Patient/" + patientId);
        resource.putArray("authorizingPrescription").addObject().put("reference", "MedicationRequest/" + requestId);
        resource.put("whenHandedOver", handedOver);
        if (prescription.hasNonNull("medicationReference")) resource.set("medicationReference", prescription.get("medicationReference"));
        else resource.set("medicationCodeableConcept", prescription.get("medicationCodeableConcept"));
        return resource;
    }

    private void stamp(ObjectNode resource, String commandId, String clinic, String hash) {
        ObjectNode meta = resource.with("meta");
        meta.put("source", "urn:adhya:care-ops:" + commandId);
        if (clinic != null && !clinic.isBlank()) {
            boolean tagged = false;
            for (JsonNode tag : meta.path("tag"))
                if ((SYSTEM + "clinic").equals(tag.path("system").asText())) tagged = true;
            if (!tagged) meta.withArray("tag").addObject().put("system", SYSTEM + "clinic").put("code", clinic);
        }
        boolean hashed = false;
        for (JsonNode extension : resource.path("extension"))
            if (COMMAND_HASH.equals(extension.path("url").asText())) hashed = true;
        if (!hashed) resource.withArray("extension").addObject().put("url", COMMAND_HASH).put("valueString", hash);
    }

    private ObjectNode provenanceFor(ObjectNode target, String actorId, String commandId, String provenanceId, String reason) {
        var resource = json.createObjectNode().put("resourceType", "Provenance")
            .put("id", provenanceId)
            .put("recorded", OffsetDateTime.now().toString());
        resource.putArray("target").addObject()
            .put("reference", target.path("resourceType").asText() + "/" + target.path("id").asText());
        resource.putArray("agent").addObject().putObject("who").putObject("identifier").put("system", SYSTEM + "iam-account").put("value", actorId);
        String origin = "urn:adhya:care-ops:" + commandId;
        var source = resource.putArray("entity").addObject().put("role", "source").putObject("what");
        if (origin.length() <= 64) source.put("reference", origin);
        else source.putObject("identifier").put("system", SYSTEM + "care-ops-command").put("value", commandId);
        if (reason != null && !reason.isBlank()) resource.putArray("reason").addObject().put("text", reason);
        resource.putObject("meta").put("source", origin);
        return resource;
    }

    private static String provenanceId(String resourceId) {
        String id = "provenance-" + resourceId;
        if (id.length() <= 64) return id;
        return "provenance-" + UUID.nameUUIDFromBytes(resourceId.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
