package com.adhya.clinical;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class WorkspaceController {
    private final WorkspaceService workspace;
    private final ClinicalService clinical;
    private final ClinicalActorContext actors;

    WorkspaceController(WorkspaceService workspace, ClinicalActorContext actors, ClinicalService clinical) {
        this.workspace = workspace;
        this.clinical = clinical;
        this.actors = actors;
    }

    @GetMapping("/portal/summary")
    Map<String, Object> summary(HttpServletRequest request) {
        return workspace.summary(actors.identity(request));
    }

    @PostMapping("/internal/workspace/appointments/{appointmentId}/encounter")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recordVisit(@PathVariable String appointmentId, HttpServletRequest request) {
        clinical.recordAppointmentEncounter(appointmentId, actors.identity(request));
    }

    @GetMapping("/internal/workspace/reminders")
    java.util.List<CareCalendar.Reminder> reminders(HttpServletRequest request) {
        return workspace.reminders(actors.identity(request));
    }

    @PostMapping("/admin/clinics")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode clinic(@RequestBody ObjectNode body, @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return workspace.createClinic(body, requestId, actors.identity(request));
    }

    @GetMapping("/reports/clinic-summary")
    Map<String, Object> report(HttpServletRequest request) {
        return workspace.report(actors.identity(request));
    }

    @GetMapping("/admin/health")
    Map<String, Object> health(HttpServletRequest request) {
        return workspace.health(actors.identity(request));
    }

    @GetMapping("/internal/workspace/assignment")
    Map<String, String> assignment(@RequestParam String clinic, @RequestParam(defaultValue = "") String opd, HttpServletRequest request) {
        actors.requireGateway(request);
        return workspace.assignment(clinic, opd);
    }
}
