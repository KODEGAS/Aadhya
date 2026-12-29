package com.adhya.clinical;

import jakarta.servlet.http.HttpServletRequest;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
class ClinicalActorContext {
    private final byte[] gatewayKey;
    private final RestClient iam;

    ClinicalActorContext(@Value("${adhya.iam-url}") String iamUrl,
                         @Value("${adhya.gateway-key}") String gatewayKey) {
        if (gatewayKey.isBlank()) throw new IllegalArgumentException("ADHYA_GATEWAY_KEY is required.");
        this.gatewayKey = gatewayKey.getBytes(StandardCharsets.UTF_8);
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.iam = RestClient.builder().baseUrl(iamUrl).requestFactory(factory).build();
    }

    Actor identity(HttpServletRequest request) {
        requireGateway(request);
        String cookie = request.getHeader("Cookie");
        String bearer = request.getHeader("Authorization");
        if (cookie == null && bearer == null) throw new ApiProblem(HttpStatus.UNAUTHORIZED, "Please sign in.");
        try {
            return iam.get().uri("/internal/workspace/session")
                .header("X-Adhya-Gateway", new String(gatewayKey, StandardCharsets.UTF_8))
                .headers(headers -> {
                    if (cookie != null) headers.set("Cookie", cookie);
                    if (bearer != null) headers.set("Authorization", bearer);
                })
                .retrieve().body(Actor.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401) throw new ApiProblem(HttpStatus.UNAUTHORIZED, "Please sign in.");
            throw ApiProblem.unavailable("Identity is temporarily unavailable.");
        }
    }

    void requireGateway(HttpServletRequest request) {
        String supplied = request.getHeader("X-Adhya-Gateway");
        if (supplied == null || !MessageDigest.isEqual(gatewayKey, supplied.getBytes(StandardCharsets.UTF_8)))
            throw new ApiProblem(HttpStatus.FORBIDDEN, "Gateway authorization failed.");
    }

    static String requestId(HttpServletRequest request) {
        String supplied = request.getHeader("X-Request-Id");
        return supplied != null && supplied.matches("[A-Za-z0-9._-]{1,80}")
            ? supplied : UUID.randomUUID().toString();
    }

    record Actor(String id, String name, String role, String clinic, String patientId) {
        boolean provider() { return role != null && Set.of("DOCTOR", "NURSE").contains(role); }
        boolean midwife() { return "MIDWIFE".equals(role); }
        boolean mother() { return "PATIENT".equals(role); }
        boolean admin() { return "ADMIN".equals(role); }
    }
}
