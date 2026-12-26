package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("!test")
class HttpOpsFhirStore implements OpsFhirStore {
    private static final Set<String> REQUIRED = Set.of("Patient", "Appointment", "MedicationDispense", "Provenance");
    private final RestClient client;
    private final ObjectMapper mapper;
    private volatile JsonNode capability;

    HttpOpsFhirStore(@Value("${adhya.fhir-url}") String url, ObjectMapper mapper) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.mapper = mapper;
    }

    @Override
    public void transaction(ArrayNode resources) {
        if (resources.isEmpty()) return;
        resources.forEach(resource -> requireResource(resource.path("resourceType").asText()));
        if (resources.size() == 1) {
            put(resources.get(0));
            return;
        }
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
            reject(ex);
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    @Override
    public ObjectNode read(String type, String id) {
        try {
            JsonNode body = client.get().uri("/{type}/{id}", type, id)
                .header("Accept", "application/fhir+json").retrieve().body(JsonNode.class);
            if (body instanceof ObjectNode resource) return resource;
            throw unavailable();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) return null;
            if (ex.getStatusCode().is4xxClientError())
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "FHIR rejected the operational record.");
            throw unavailable();
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private void put(JsonNode resource) {
        try {
            client.put().uri("/{type}/{id}", resource.path("resourceType").asText(), resource.path("id").asText())
                .header("Content-Type", "application/fhir+json").body(resource).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            reject(ex);
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private void requireResource(String resourceType) {
        JsonNode current = capability == null ? loadCapability() : capability;
        boolean supported = false;
        for (JsonNode resource : current.path("rest").path(0).path("resource"))
            if (resourceType.equals(resource.path("type").asText())) supported = true;
        if (!supported)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR resource type is not supported: " + resourceType);
    }

    private synchronized JsonNode loadCapability() {
        if (capability != null) return capability;
        try {
            JsonNode metadata = client.get().uri("/metadata").retrieve().body(JsonNode.class);
            if (metadata == null || !"CapabilityStatement".equals(metadata.path("resourceType").asText()))
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR CapabilityStatement is unavailable.");
            var supported = new java.util.HashSet<String>();
            metadata.path("rest").path(0).path("resource").forEach(resource -> supported.add(resource.path("type").asText()));
            var missing = REQUIRED.stream().filter(type -> !supported.contains(type)).toList();
            if (!missing.isEmpty())
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR capabilities are incomplete: " + String.join(",", missing));
            capability = metadata;
            return metadata;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR CapabilityStatement could not be read.");
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FHIR is temporarily unavailable.");
    }

    private static void reject(RestClientResponseException ex) {
        if (ex.getStatusCode().is4xxClientError())
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "FHIR rejected the operational record.");
        throw unavailable();
    }
}
