package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/v1/events")
class OperationsController {
    private final InternalServiceAuth auth;
    private final OperationsService service;

    OperationsController(InternalServiceAuth auth, OperationsService service) {
        this.auth = auth;
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    void accept(@RequestHeader("X-Adhya-Service-Key") String key, @RequestBody JsonNode event) {
        auth.require(key);
        service.acceptEvent(event);
    }
}
