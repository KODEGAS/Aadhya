package com.adhya.clinical;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ClinicalController {
    private final ClinicalService service;
    private final ClinicalActorContext actors;

    ClinicalController(ClinicalService service, ClinicalActorContext actors) {
        this.service = service;
        this.actors = actors;
    }

    @PostMapping("/patients/mothers")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> registerMother(@RequestBody ObjectNode body,
                                       @RequestHeader("Idempotency-Key") String requestId,
                                       HttpServletRequest request) {
        return service.registerMother(body, requestId, actors.identity(request));
    }

    @GetMapping("/patients/mothers/{id}")
    Map<String, Object> mother(@PathVariable String id, HttpServletRequest request) {
        return service.getMother(id, actors.identity(request));
    }

    @PostMapping("/patients/mothers/{id}/pregnancies")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> pregnancy(@PathVariable String id, @RequestBody ObjectNode body,
                                  @RequestHeader("Idempotency-Key") String requestId,
                                  HttpServletRequest request) {
        return service.createPregnancy(id, body, requestId, actors.identity(request));
    }

    @GetMapping("/pregnancies/{id}")
    Map<String, Object> pregnancy(@PathVariable String id, HttpServletRequest request) {
        return service.getPregnancy(id, actors.identity(request));
    }

    @GetMapping("/pregnancies/{id}/observations")
    List<Map<String, Object>> observations(@PathVariable String id, HttpServletRequest request) {
        return service.observations(id, actors.identity(request));
    }

    @PostMapping("/pregnancies/{id}/observations")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> observation(@PathVariable String id, @RequestBody ObjectNode body,
                                    @RequestHeader("Idempotency-Key") String requestId,
                                    HttpServletRequest request) {
        return service.createObservation(id, body, requestId, actors.identity(request));
    }

    @GetMapping("/pregnancies/{id}/ultrasounds")
    List<Map<String, Object>> ultrasounds(@PathVariable String id, HttpServletRequest request) {
        return service.ultrasounds(id, actors.identity(request));
    }

    @PostMapping("/pregnancies/{id}/ultrasounds")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> ultrasound(@PathVariable String id, @RequestBody ObjectNode body,
                                   @RequestHeader("Idempotency-Key") String requestId,
                                   HttpServletRequest request) {
        return service.createUltrasound(id, body, requestId, actors.identity(request));
    }

    @GetMapping("/pregnancies/{id}/delivery")
    Map<String, Object> delivery(@PathVariable String id, HttpServletRequest request) {
        return service.getDelivery(id, actors.identity(request));
    }

    @PostMapping("/pregnancies/{id}/delivery")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> delivery(@PathVariable String id, @RequestBody ObjectNode body,
                                 @RequestHeader("Idempotency-Key") String requestId,
                                 HttpServletRequest request) {
        return service.recordDelivery(id, body, requestId, actors.identity(request));
    }

    @GetMapping("/children")
    List<Map<String, Object>> children(HttpServletRequest request) {
        return service.children(actors.identity(request));
    }

    @GetMapping("/children/{id}/overview")
    Map<String, Object> child(@PathVariable String id, HttpServletRequest request) {
        return service.getChild(id, actors.identity(request));
    }

    @PostMapping("/patients/{patientId}/medication-requests")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> medicationRequest(@PathVariable String patientId, @RequestBody ObjectNode body,
                                           @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.createMedicationRequest(patientId, body, requestId, actors.identity(request));
    }

    @GetMapping("/patients/{patientId}/medication-requests")
    List<Map<String, Object>> medicationRequests(@PathVariable String patientId, HttpServletRequest request) {
        return service.medicationRequests(patientId, actors.identity(request));
    }

    @PostMapping("/children/{childId}/chdr")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> chdr(@PathVariable String childId, @RequestBody ObjectNode body,
                              @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.createChdrRecord(childId, body, requestId, actors.identity(request));
    }

    @GetMapping("/children/{childId}/chdr")
    List<Map<String, Object>> chdrRecords(@PathVariable String childId, HttpServletRequest request) {
        return service.chdr(childId, actors.identity(request));
    }

    @GetMapping("/patients/mothers")
    List<com.fasterxml.jackson.databind.node.ObjectNode> mothers(HttpServletRequest request) {
        return service.mothers(actors.identity(request));
    }

    @GetMapping("/pregnancies")
    List<com.fasterxml.jackson.databind.node.ObjectNode> pregnancies(HttpServletRequest request) {
        return service.pregnancies(actors.identity(request));
    }

    @GetMapping("/pregnancies/{id}/postpartum-visits")
    List<com.fasterxml.jackson.databind.node.ObjectNode> postpartum(@PathVariable String id, HttpServletRequest request) {
        return service.postpartum(id, actors.identity(request));
    }

    @PostMapping("/pregnancies/{id}/postpartum-visits")
    @ResponseStatus(HttpStatus.CREATED)
    com.fasterxml.jackson.databind.node.ObjectNode postpartum(@PathVariable String id, @RequestBody com.fasterxml.jackson.databind.node.ObjectNode body,
                                                             @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.createPostpartum(id, body, requestId, actors.identity(request));
    }

    @PostMapping("/children")
    @ResponseStatus(HttpStatus.CREATED)
    com.fasterxml.jackson.databind.node.ObjectNode child(@RequestBody com.fasterxml.jackson.databind.node.ObjectNode body,
                                                         @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.registerChild(body, requestId, actors.identity(request));
    }

    @GetMapping("/children/{childId}/{section:growth|vaccinations|visits|feeding|supplements|assessments|dental|risks|special-care}")
    List<com.fasterxml.jackson.databind.node.ObjectNode> section(@PathVariable String childId, @PathVariable String section, HttpServletRequest request) {
        return service.sectionRecords(childId, section, actors.identity(request));
    }

    @PostMapping("/children/{childId}/{section:growth|vaccinations|visits|feeding|supplements|assessments|dental|risks|special-care}")
    @ResponseStatus(HttpStatus.CREATED)
    com.fasterxml.jackson.databind.node.ObjectNode section(@PathVariable String childId, @PathVariable String section,
                                                           @RequestBody com.fasterxml.jackson.databind.node.ObjectNode body,
                                                           @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.createSection(childId, section, body, requestId, actors.identity(request));
    }

    @GetMapping(value = "/fhir/Patient/{id}", produces = "application/fhir+json")
    com.fasterxml.jackson.databind.node.ObjectNode patientExport(@PathVariable String id, HttpServletRequest request) {
        return service.exportPatient(id, false, 1, actors.identity(request));
    }

    @GetMapping(value = "/fhir/Patient/{id}/$everything", produces = "application/fhir+json")
    com.fasterxml.jackson.databind.node.ObjectNode everything(@PathVariable String id, @RequestParam(defaultValue = "1") int page,
             HttpServletRequest request) {
        return service.exportPatient(id, true, page, actors.identity(request));
    }

    @GetMapping("/children/{childId}/vaccine-forecast")
    CareCalendar.Forecast forecast(@PathVariable String childId, HttpServletRequest request) {
        return service.vaccineForecast(childId, actors.identity(request));
    }

    @PostMapping("/children/{childId}/vaccine-forecast")
    CareCalendar.Forecast publishForecast(@PathVariable String childId, @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.publishForecast(childId, requestId, actors.identity(request));
    }

    @PatchMapping("/children/{childId}/{section:growth|vaccinations|visits|feeding|supplements|assessments|dental|risks|special-care}/{recordId}")
    com.fasterxml.jackson.databind.node.ObjectNode correctSection(@PathVariable String childId, @PathVariable String section,
             @PathVariable String recordId, @RequestBody com.fasterxml.jackson.databind.node.ObjectNode body,
             @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.reviseSection(childId, section, recordId, body, requestId, actors.identity(request), false);
    }

    @PatchMapping("/children/{childId}/{section:assessments|dental}/{recordId}/verify")
    com.fasterxml.jackson.databind.node.ObjectNode verifySection(@PathVariable String childId, @PathVariable String section,
             @PathVariable String recordId, @RequestBody com.fasterxml.jackson.databind.node.ObjectNode body,
             @RequestHeader("Idempotency-Key") String requestId, HttpServletRequest request) {
        return service.reviseSection(childId, section, recordId, body, requestId, actors.identity(request), true);
    }
}
