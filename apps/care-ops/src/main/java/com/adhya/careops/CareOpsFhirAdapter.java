package com.adhya.careops;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Component
class CareOpsFhirAdapter {
    private final RestClient client;
    private final ObjectMapper json;

    CareOpsFhirAdapter(@Value("${adhya.fhir-url}") String url, ObjectMapper json) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.json = json;
    }

    void write(ObjectNode resource) {
        try {
            client.put().uri("/{type}/{id}", resource.path("resourceType").asText(), resource.path("id").asText())
                .header("Content-Type", "application/fhir+json").body(resource).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError())
                throw new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "FHIR rejected the operational record.");
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "FHIR has not confirmed the record.");
        } catch (RestClientException ex) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "FHIR is temporarily unavailable.");
        }
    }

    void requirePatient(String patientId) {
        try {
            client.get().uri("/Patient/{id}", patientId).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "The FHIR patient subject does not exist.");
        } catch (RestClientException ex) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "FHIR is temporarily unavailable.");
        }
    }

    ObjectNode appointment(String id, String patientId, String clinic, String startsAt, String endsAt, String reason) {
        var resource = json.createObjectNode().put("resourceType", "Appointment").put("id", id).put("status", "booked");
        resource.putObject("subject").put("reference", "Patient/" + patientId);
        var participant = resource.putArray("participant").addObject();
        participant.putObject("actor").put("reference", "Location/" + clinic);
        participant.put("status", "accepted");
        resource.put("start", startsAt);
        resource.put("end", endsAt);
        resource.put("description", reason == null ? "Synthetic appointment" : reason);
        return resource;
    }

    ObjectNode dispense(String id, String patientId, String requestId) {
        var resource = json.createObjectNode().put("resourceType", "MedicationDispense").put("id", id).put("status", "completed");
        resource.putObject("subject").put("reference", "Patient/" + patientId);
        resource.putObject("authorizingPrescription").putArray("reference").add("MedicationRequest/" + requestId);
        return resource;
    }
}
