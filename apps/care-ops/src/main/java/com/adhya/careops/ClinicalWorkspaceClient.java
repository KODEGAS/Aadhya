package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
class ClinicalWorkspaceClient {
    private final RestClient clinical;

    ClinicalWorkspaceClient(@Value("${ADHYA_CLINICAL_URL:http://127.0.0.1:8082}") String url,
                           @Value("${adhya.gateway-key}") String key) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        clinical = RestClient.builder().baseUrl(url).requestFactory(factory).defaultHeader("X-Adhya-Gateway", key).build();
    }

    JsonNode read(HttpServletRequest request) {
        try {
            var call = clinical.get().uri("/api/v1/internal/workspace/reminders");
            call.headers(headers -> copyAuthorization(request, headers));
            JsonNode data = call.retrieve().body(JsonNode.class);
            if (data != null && data.isArray()) return data;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Child reminders are temporarily unavailable.");
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Child reminders are temporarily unavailable.");
    }
    void recordVisit(String fhirAppointmentId, HttpServletRequest request) {
        try {
            clinical.post().uri("/api/v1/internal/workspace/appointments/{appointmentId}/encounter", fhirAppointmentId)
                .headers(headers -> copyAuthorization(request, headers)).retrieve().toBodilessEntity();
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The clinical visit could not be confirmed. Retry the update.");
        }
    }

    private static void copyAuthorization(HttpServletRequest request, org.springframework.http.HttpHeaders headers) {
        for (String header : java.util.List.of("Cookie", "Authorization", "X-Request-Id")) {
            String value = request.getHeader(header);
            if (value != null) headers.set(header, value);
        }
    }
}
