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

    void requirePatient(String patientId) {
        if (store.read("Patient", patientId) == null)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The FHIR patient subject does not exist.");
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
        if (clinic != null && !clinic.isBlank())
            participants.addObject().put("status", "accepted").putObject("actor").put("reference", "Location/" + clinic);
        resource.put("start", startsAt);
        resource.put("end", endsAt);
        resource.put("description", reason == null ? "Synthetic appointment" : reason);
        if (clinic != null && !clinic.isBlank()) resource.putArray("extension").addObject()
            .put("url", SYSTEM + "clinic").put("valueString", clinic);
        return resource;
    }

    ObjectNode dispense(String id, String patientId, String requestId, String handedOver) {
        var resource = json.createObjectNode().put("resourceType", "MedicationDispense").put("id", id).put("status", "completed");
        resource.putObject("subject").put("reference", "Patient/" + patientId);
        resource.putArray("authorizingPrescription").addObject().put("reference", "MedicationRequest/" + requestId);
        resource.put("whenHandedOver", handedOver);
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
        resource.putArray("agent").addObject().putObject("who").put("reference", "Practitioner/" + actorId);
        resource.putArray("entity").addObject().put("role", "source").putObject("what")
            .put("reference", "urn:adhya:care-ops:" + commandId);
        if (reason != null && !reason.isBlank()) resource.putArray("reason").addObject().put("text", reason);
        resource.putObject("meta").put("source", "urn:adhya:care-ops:" + commandId);
        return resource;
    }

    private static String provenanceId(String resourceId) {
        String id = "provenance-" + resourceId;
        if (id.length() <= 64) return id;
        return "provenance-" + UUID.nameUUIDFromBytes(resourceId.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
