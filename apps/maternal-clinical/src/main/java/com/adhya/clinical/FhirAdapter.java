package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.time.Duration;
import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
class FhirAdapter {
    private static final String SYSTEM = "https://example.test/adhya/";
    private final RestClient client;
    private final ObjectMapper mapper;
    private final FhirCapabilityService capabilities;

    FhirAdapter(@Value("${adhya.fhir-url}") String url, ObjectMapper mapper, FhirCapabilityService capabilities) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.mapper = mapper;
        this.capabilities = capabilities;
    }

    void write(ObjectNode resource) {
        capabilities.requireResource(resource.path("resourceType").asText());
        try {
            client.put().uri("/{type}/{id}", resource.path("resourceType").asText(), resource.path("id").asText())
                .header("Content-Type", "application/fhir+json")
                .body(resource).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError())
                throw new ApiProblem(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                    "FHIR rejected the clinical record.");
            throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR is temporarily unavailable.");
        }
    }

    void writeTransaction(ArrayNode resources) {
        if (resources.isEmpty()) return;
        resources.forEach(resource -> capabilities.requireResource(resource.path("resourceType").asText()));
        var bundle = mapper.createObjectNode().put("resourceType", "Bundle").put("type", "transaction");
        var entries = bundle.putArray("entry");
        resources.forEach(resource -> {
            ObjectNode entry = entries.addObject();
            entry.set("resource", resource);
            entry.putObject("request").put("method", "PUT")
                .put("url", resource.path("resourceType").asText() + "/" + resource.path("id").asText());
        });
        try {
            client.post().uri("").header("Content-Type", "application/fhir+json")
                .body(bundle).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError())
                throw new ApiProblem(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                    "FHIR rejected the clinical transaction.");
            throw ApiProblem.unavailable("FHIR has not confirmed the clinical transaction.");
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR is temporarily unavailable.");
        }
    }

    ObjectNode patient(String id, String name, String dob, String opd) {
        var resource = mapper.createObjectNode().put("resourceType", "Patient").put("id", "mother-" + id);
        resource.putArray("name").addObject().put("text", name);
        resource.put("birthDate", dob);
        resource.putArray("identifier").addObject().put("system", SYSTEM + "opd").put("value", opd);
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
        resource.putObject("extension").put("url", SYSTEM + "pregnancy")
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

    ObjectNode provenance(String id, String patientId, String actorId, String targetType, String targetId) {
        var resource = mapper.createObjectNode().put("resourceType", "Provenance")
            .put("id", "provenance-" + id).put("recorded", java.time.OffsetDateTime.now().toString());
        resource.putArray("target").addObject().put("reference", targetType + "/" + targetId);
        resource.putArray("agent").addObject().putObject("who").put("reference", "Practitioner/" + actorId);
        resource.putObject("entity").put("role", "source").putObject("what").put("reference", "Patient/" + patientId);
        return resource;
    }
}
