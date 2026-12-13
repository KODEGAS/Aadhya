package com.adhya.careops;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class InternalServiceAuth {
    private final byte[] expected;

    InternalServiceAuth(@Value("${adhya.internal-service-key}") String key) {
        if (key.isBlank()) throw new IllegalArgumentException("ADHYA_INTERNAL_SERVICE_KEY is required.");
        expected = key.getBytes(StandardCharsets.UTF_8);
    }

    void require(String supplied) {
        if (supplied == null || !MessageDigest.isEqual(expected, supplied.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Internal service authorization failed.");
    }
}
