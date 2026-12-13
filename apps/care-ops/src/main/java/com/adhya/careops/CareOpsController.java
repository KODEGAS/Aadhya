package com.adhya.careops;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class CareOpsController {
    private final CareOpsActorContext actors;
    private final OperationsService operations;

    CareOpsController(CareOpsActorContext actors, OperationsService operations) {
        this.actors = actors;
        this.operations = operations;
    }

    @GetMapping({"/alerts", "/notifications"})
    List<Map<String, Object>> alerts(HttpServletRequest request) {
        return operations.alerts(actors.identity(request));
    }

    @PostMapping("/alerts/{id}/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acknowledge(@PathVariable String id, HttpServletRequest request) {
        operations.acknowledge(id, actors.identity(request));
    }
}
