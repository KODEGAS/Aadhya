package com.adhya.demo;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Profile({"clinical","care-operations"})
class CareOpsTrust {
    private static final String HEADER = "X-Adhya-Care-Operations";
    private final String key;

    CareOpsTrust(@Value("${adhya.care-operations-key}") String key, @Value("${adhya.gateway-key}") String gatewayKey) {
        if (key.length() < 32 || key.equals(gatewayKey))
            throw new IllegalArgumentException("Configure a separate care operations service key.");
        this.key = key;
    }

    void require(HttpServletRequest request) {
        String value = request.getHeader(HEADER);
        if (value == null || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),
            value.getBytes(StandardCharsets.UTF_8))) throw ApiProblem.forbidden();
    }

    RestClient client(String url) {
        return ActorContext.client(url).mutate().defaultHeader(HEADER,key).build();
    }
}
