package org.adhya.maternal.api;

import jakarta.validation.Valid;
import java.util.regex.Pattern;
import org.adhya.maternal.registration.MotherRegistrationService;
import org.hl7.fhir.r4.model.Patient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/mothers", produces = "application/fhir+json")
public class MotherController {
    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._~:-]{16,128}");
    private static final Pattern FHIR_ID = Pattern.compile("[A-Za-z0-9.-]{1,64}");

    private final MotherRegistrationService service;
    private final FhirJson fhirJson;

    public MotherController(MotherRegistrationService service, FhirJson fhirJson) {
        this.service = service;
        this.fhirJson = fhirJson;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> register(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MotherRegistrationRequest request) {
        if (!IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid", "Idempotency-Key must be 16 to 128 safe characters.");
        }
        Patient patient = service.register(jwt, idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.LOCATION, "/api/v1/mothers/" + patient.getIdElement().getIdPart())
                .contentType(MediaType.parseMediaType("application/fhir+json"))
                .body(fhirJson.encode(patient));
    }

    @GetMapping("/{fhirPatientId}")
    public ResponseEntity<String> read(@AuthenticationPrincipal Jwt jwt, @PathVariable String fhirPatientId) {
        if (!FHIR_ID.matcher(fhirPatientId).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid", "FHIR Patient id is invalid.");
        }
        Patient patient = service.read(jwt, fhirPatientId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/fhir+json"))
                .body(fhirJson.encode(patient));
    }
}
