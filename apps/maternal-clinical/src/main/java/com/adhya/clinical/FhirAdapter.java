package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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

    FhirAdapter(@Value("${adhya.fhir-url}") String url, ObjectMapper mapper) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.mapper = mapper;
    }

    void write(ObjectNode resource) {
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
}
