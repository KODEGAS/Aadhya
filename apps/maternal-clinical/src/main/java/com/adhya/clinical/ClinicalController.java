package com.adhya.clinical;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ClinicalController {
    private final ClinicalService service;

    ClinicalController(ClinicalService service) { this.service = service; }

    @PostMapping("/patients/mothers")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> registerMother(@RequestBody ObjectNode body,
                                       @RequestHeader("Idempotency-Key") String requestId) {
        return service.registerMother(body, requestId);
    }

    @GetMapping("/patients/mothers/{id}")
    Map<String, Object> mother(@PathVariable String id) { return service.getMother(id); }

    @PostMapping("/patients/mothers/{id}/pregnancies")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> pregnancy(@PathVariable String id, @RequestBody ObjectNode body,
                                  @RequestHeader("Idempotency-Key") String requestId) {
        return service.createPregnancy(id, body, requestId);
    }

    @GetMapping("/pregnancies/{id}")
    Map<String, Object> pregnancy(@PathVariable String id) { return service.getPregnancy(id); }
}
