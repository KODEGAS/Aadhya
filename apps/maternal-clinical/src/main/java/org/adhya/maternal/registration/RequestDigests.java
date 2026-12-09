package org.adhya.maternal.registration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.adhya.maternal.api.MotherRegistrationRequest;
import org.springframework.stereotype.Component;

@Component
public class RequestDigests {
    private final ObjectMapper objectMapper;

    public RequestDigests(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String requestHash(MotherRegistrationRequest request) {
        try {
            return digest(objectMapper.writeValueAsBytes(request));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Request could not be normalized.", exception);
        }
    }

    public String keyHash(String key) {
        return digest(key.getBytes(StandardCharsets.UTF_8));
    }

    private String digest(byte[] value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
