package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FhirCapabilityController {
    private final FhirCapabilityService capabilities;
    private final ClinicalActorContext actors;

    FhirCapabilityController(FhirCapabilityService capabilities, ClinicalActorContext actors) {
        this.capabilities = capabilities;
        this.actors = actors;
    }

    @GetMapping("/internal/v1/fhir/capability")
    JsonNode capability(HttpServletRequest request) {
        actors.requireGateway(request);
        return capabilities.cached();
    }
}
