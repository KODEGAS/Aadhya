package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
class FhirCapabilityService {
    private static final Set<String> REQUIRED = Set.of("Patient", "Appointment", "Encounter", "MedicationRequest", "MedicationDispense", "QuestionnaireResponse", "Observation", "Immunization", "ImmunizationRecommendation", "Condition", "EpisodeOfCare", "DiagnosticReport", "Provenance", "AuditEvent", "Organization", "Location");
    private final RestClient client;
    private volatile JsonNode capability;

    FhirCapabilityService(@Value("${adhya.fhir-url}") String url) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    synchronized JsonNode validate() {
        try {
            JsonNode metadata = client.get().uri("/metadata").retrieve().body(JsonNode.class);
            if (metadata == null || !"CapabilityStatement".equals(metadata.path("resourceType").asText())
                || !"4.0.1".equals(metadata.path("fhirVersion").asText()))
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR CapabilityStatement is unavailable.");
            var resources = metadata.path("rest").path(0).path("resource");
            var supported = new java.util.HashSet<String>();
            resources.forEach(resource -> supported.add(resource.path("type").asText()));
            var missing = REQUIRED.stream().filter(type -> !supported.contains(type)).toList();
            if (!missing.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR capabilities are incomplete: " + String.join(",", missing));
            capability = metadata;
            return metadata;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR CapabilityStatement could not be read.");
        }
    }

    void requireResource(String resourceType) {
        JsonNode current = capability;
        if (current == null) current = validate();
        boolean supported = false;
        for (JsonNode resource : current.path("rest").path(0).path("resource"))
            if (resourceType.equals(resource.path("type").asText())) supported = true;
        if (!supported) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR resource type is not supported: " + resourceType);
    }

    JsonNode cached() { return capability == null ? validate() : capability; }
}
