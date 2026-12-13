package com.adhya.careops;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CareOpsHealthController {
    private final String serviceName;

    public CareOpsHealthController(
            @Value("${spring.application.name:adhya-care-ops}") String serviceName) {
        this.serviceName = serviceName;
    }

    @GetMapping("/healthz")
    Map<String, String> health() {
        return Map.of("status", "UP", "service", serviceName);
    }
}
