package com.adhya.events;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EventProcessorHealthController {
    private final String serviceName;

    public EventProcessorHealthController(
            @Value("${spring.application.name:adhya-event-processor}") String serviceName) {
        this.serviceName = serviceName;
    }

    @GetMapping("/healthz")
    Map<String, String> health() {
        return Map.of("status", "UP", "service", serviceName);
    }
}
