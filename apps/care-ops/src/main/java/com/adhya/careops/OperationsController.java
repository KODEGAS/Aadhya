package com.adhya.careops;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
class OperationsController {
    private final InternalServiceAuth auth;
    private final OperationsService service;
    private final CareOpsActorContext actors;
    private final ClinicalWorkspaceClient clinical;

    OperationsController(InternalServiceAuth auth, OperationsService service, CareOpsActorContext actors, ClinicalWorkspaceClient clinical) {
        this.auth = auth;
        this.service = service;
        this.actors = actors;
        this.clinical = clinical;
    }

    @PostMapping("/internal/v1/events")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void accept(@RequestHeader("X-Adhya-Service-Key") String key, @RequestBody JsonNode event) {
        auth.require(key);
        service.acceptEvent(event);
    }

    @PostMapping("/api/v1/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> createAppointment(@RequestBody ObjectNode body, @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.createAppointment(body, actors.identity(request), requestId);
    }

    @GetMapping("/api/v1/appointments")
    List<Map<String, Object>> appointments(HttpServletRequest request) {
        return service.appointments(actors.identity(request));
    }

    @PostMapping("/api/v1/appointments/{id}/{action}")
    Map<String, Object> transitionAppointment(@PathVariable String id, @PathVariable String action,
            @RequestHeader("Idempotency-Key") String requestId, @RequestBody(required = false) ObjectNode body, HttpServletRequest request) {
        String status = switch (action) {
            case "cancel" -> "CANCELLED";
            case "complete" -> "COMPLETED";
            case "no-show" -> "NO_SHOW";
            case "reschedule" -> "RESCHEDULE";
            default -> throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown appointment action.");
        };
        return service.transitionAppointment(id, status, body, actors.identity(request), requestId,
            fhirAppointmentId -> clinical.recordVisit(fhirAppointmentId, request));
    }

    @PostMapping("/api/v1/medication-collections")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> createCollection(@RequestBody ObjectNode body, HttpServletRequest request) {
        body.put("idempotencyKey", request.getHeader("Idempotency-Key"));
        return service.createCollection(body, actors.identity(request));
    }

    @GetMapping("/api/v1/medication-collections")
    List<Map<String, Object>> collections(HttpServletRequest request) {
        return service.collections(actors.identity(request));
    }

    @PostMapping("/api/v1/medication-collections/{id}/collect")
    Map<String, Object> collect(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String requestId, HttpServletRequest request) {
        return service.collect(id, actors.identity(request), requestId);
    }

    @PostMapping("/api/v1/children/{id}/reminders/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acknowledgeReminder(@PathVariable String id, @RequestBody ObjectNode body, HttpServletRequest request) {
        var actor = actors.identity(request);
        if (!actor.midwife()) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN);
        service.acknowledgeReminder(id, "childId", body.path("key").asText(""), actor, clinical.read(request));
    }

    @GetMapping("/api/v1/notifications/reminders")
    Map<String, Object> reminders(HttpServletRequest request) {
        var actor = actors.identity(request);
        if (actor.admin()) return Map.of("reminders", List.of(), "acks", Map.of());
        return service.reminders(actor, clinical.read(request));
    }

    @PostMapping("/api/v1/appointments/{id}/reminders/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acknowledgeAppointmentReminder(@PathVariable String id, @RequestBody ObjectNode body, HttpServletRequest request) {
        var actor = actors.identity(request);
        service.acknowledgeReminder(id, "appointmentId", body.path("key").asText(""), actor, service.appointmentReminders(actor));
    }

    @GetMapping("/api/v1/admin/audit-logs")
    List<Map<String, Object>> audit(HttpServletRequest request) {
        return service.auditLog(actors.identity(request));
    }

    @PostMapping("/api/v1/chdr/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> chdrTask(@RequestBody ObjectNode body, HttpServletRequest request) {
        return service.createChdrTask(body, actors.identity(request));
    }
}
