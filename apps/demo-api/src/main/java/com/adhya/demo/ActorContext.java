package com.adhya.demo;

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
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
class ActorContext {
    private final String key;
    private final RestClient identity;

    ActorContext(@Value("${adhya.iam-url}") String authority, @Value("${adhya.gateway-key}") String key) {
        if (key.length() < 32) throw new IllegalArgumentException("A random gateway key is required.");
        this.key = key;
        this.identity = client(authority);
    }

    static RestClient client(String base) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory).baseUrl(base).build();
    }

    void requireGateway(HttpServletRequest request) {
        String supplied = request.getHeader("X-Adhya-Gateway");
        if (supplied == null || !MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            throw ApiProblem.forbidden();
        }
    }

    Actor identity(HttpServletRequest request) {
        requireGateway(request);
        String cookie = request.getHeader("Cookie");
        String bearer = request.getHeader("Authorization");
        if (cookie == null && bearer == null) throw new ApiProblem(HttpStatus.UNAUTHORIZED, "Please sign in.");
        try {
            var actor = identity.get().uri("/internal/workspace/session")
                .header("X-Adhya-Gateway", key).headers(headers -> {
                    if (cookie != null) headers.set("Cookie",cookie);
                    if (bearer != null) headers.set("Authorization",bearer);
                })
                .header("X-Request-Id", requestId(request)).retrieve().body(Actor.class);
            if (actor == null) throw new ApiProblem(HttpStatus.UNAUTHORIZED, "Please sign in.");
            return actor;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401)
                throw new ApiProblem(HttpStatus.UNAUTHORIZED, "Please sign in.");
            if (ex.getStatusCode().value() == 403) throw ApiProblem.forbidden();
            throw ApiProblem.unavailable("Identity is temporarily unavailable.");
        } catch (ResourceAccessException ex) {
            throw ApiProblem.unavailable("Identity is temporarily unavailable.");
        }
    }

    static String requestId(HttpServletRequest request) {
        String supplied = request.getHeader("X-Request-Id");
        if (supplied != null && supplied.matches("[A-Za-z0-9._-]{1,80}")) return supplied;
        Object generated = request.getAttribute("adhya-request-id");
        if (generated != null) return generated.toString();
        String id = UUID.randomUUID().toString();
        request.setAttribute("adhya-request-id", id);
        return id;
    }

    record Actor(String id, String name, String role, String clinic, String patientId) {
        boolean provider() { return Set.of("DOCTOR", "NURSE").contains(role); }
        boolean midwife() { return "MIDWIFE".equals(role); }
        boolean mother() { return "PATIENT".equals(role); }
        boolean admin() { return "ADMIN".equals(role); }
    }
}
