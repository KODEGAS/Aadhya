package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@Profile("!test")
class HttpFhirStore implements FhirStore {
    private final RestClient client;
    private final ObjectMapper mapper;
    private final FhirCapabilityService capabilities;

    HttpFhirStore(@Value("${adhya.fhir-url}") String url, ObjectMapper mapper, FhirCapabilityService capabilities) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.mapper = mapper;
        this.capabilities = capabilities;
    }

    @Override
    public void transaction(ArrayNode resources) {
        if (resources.isEmpty()) return;
        resources.forEach(resource -> capabilities.requireResource(resource.path("resourceType").asText()));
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
            throw ApiProblem.unavailable("FHIR is temporarily unavailable.");
        }
    }

    @Override
    public java.util.List<ObjectNode> search(String type, String field, String value) {
        try {
            JsonNode body = client.get().uri(builder -> builder.path("/{type}")
                    .queryParam(field, value).queryParam("_count", "200").build(type))
                .header("Accept", "application/fhir+json").retrieve().body(JsonNode.class);
            var found = new java.util.ArrayList<ObjectNode>();
            if (body != null) body.path("entry").forEach(entry -> {
                if (entry.path("resource") instanceof ObjectNode resource) found.add(resource);
            });
            return found;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError())
                throw new ApiProblem(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "FHIR rejected the search.");
            throw ApiProblem.unavailable("FHIR has not confirmed the search.");
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR is temporarily unavailable.");
        }
    }

    @Override
    public ObjectNode read(String type, String id) {
        try {
            JsonNode body = client.get().uri("/{type}/{id}", type, id)
                .header("Accept", "application/fhir+json").retrieve().body(JsonNode.class);
            if (body instanceof ObjectNode resource) return resource;
            throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) return null;
            if (ex.getStatusCode().is4xxClientError())
                throw new ApiProblem(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                    "FHIR rejected the clinical record.");
            throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR is temporarily unavailable.");
        }
    }

    @Override
    public ObjectNode patientEverything(String id) {
        try {
            ObjectNode bundle = client.get().uri("/Patient/{id}/$everything", id)
                .header("Accept", "application/fhir+json").retrieve().body(ObjectNode.class);
            if (bundle == null || !"Bundle".equals(bundle.path("resourceType").asText()))
                throw ApiProblem.unavailable("FHIR has not confirmed the export.");
            for (JsonNode link : bundle.path("link")) if ("next".equals(link.path("relation").asText()))
                throw ApiProblem.unavailable("This FHIR server requires a different export pagination contract.");
            return bundle;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) throw ApiProblem.absent();
            throw ApiProblem.unavailable("FHIR export is temporarily unavailable.");
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR export is temporarily unavailable.");
        }
    }

    private void put(JsonNode resource) {
        try {
            client.put().uri("/{type}/{id}", resource.path("resourceType").asText(), resource.path("id").asText())
                .header("Content-Type", "application/fhir+json").body(resource).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            reject(ex);
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR is temporarily unavailable.");
        }
    }

    private static void reject(RestClientResponseException ex) {
        if (ex.getStatusCode().is4xxClientError())
            throw new ApiProblem(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                "FHIR rejected the clinical record.");
        throw ApiProblem.unavailable("FHIR has not confirmed the clinical record.");
    }
}
