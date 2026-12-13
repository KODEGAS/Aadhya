package com.adhya.clinical;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ClinicalHealthController {
    private final String serviceName;

    public ClinicalHealthController(
            @Value("${spring.application.name:adhya-maternal-clinical}") String serviceName) {
        this.serviceName = serviceName;
    }

    @GetMapping("/healthz")
    Map<String, String> health() {
        return Map.of("status", "UP", "service", serviceName);
    }
}
