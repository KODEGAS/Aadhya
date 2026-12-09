package org.adhya.maternal.registration;

import ca.uhn.fhir.rest.api.MethodOutcome;
import ca.uhn.fhir.rest.client.api.IGenericClient;
import ca.uhn.fhir.rest.server.exceptions.BaseServerResponseException;
import ca.uhn.fhir.rest.server.exceptions.ResourceNotFoundException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.adhya.maternal.api.ApiException;
import org.adhya.maternal.api.MotherRegistrationRequest;
import org.hl7.fhir.r4.model.ContactPoint;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Reference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class MotherRegistrationService {
    private final IGenericClient fhir;
    private final RegistrationCommandRepository commands;
    private final RequestDigests digests;
    private final ClinicScope clinicScope;
    private final String opdSystem;

    public MotherRegistrationService(IGenericClient fhir, RegistrationCommandRepository commands,
            RequestDigests digests, ClinicScope clinicScope,
            @Value("${maternal.opd-identifier-system}") String opdSystem) {
        this.fhir = fhir;
        this.commands = commands;
        this.digests = digests;
        this.clinicScope = clinicScope;
        if (!java.net.URI.create(opdSystem).isAbsolute()) {
            throw new IllegalArgumentException("OPD_IDENTIFIER_SYSTEM must be an absolute URI.");
        }
        this.opdSystem = opdSystem;
    }

    public Patient register(Jwt jwt, String idempotencyKey, MotherRegistrationRequest request) {
        String subject = clinicScope.requireSubject(jwt);
        clinicScope.requireClinic(jwt, request.clinicId());
        requireOrganization(request.clinicId());

        String keyHash = digests.keyHash(idempotencyKey);
        RegistrationCommand command = commands.begin(subject, keyHash, digests.requestHash(request));
        if (command.completed()) {
            Patient completed = readPatient(command.fhirPatientId());
            String clinicId = requireClinicScope(jwt, completed);
            commands.recordRead(subject, completed.getIdElement().getIdPart(), clinicId);
            return completed;
        }

        Patient submitted = buildPatient(request, command.opdIdentifier());
        try {
            String conditionalUrl = "Patient?identifier="
                    + URLEncoder.encode(opdSystem + "|" + command.opdIdentifier(), StandardCharsets.UTF_8);
            MethodOutcome outcome = fhir.create().resource(submitted).conditionalByUrl(conditionalUrl).execute();
            String patientId = outcome.getId() == null ? null : outcome.getId().getIdPart();
            if (patientId == null || patientId.isBlank()) {
                throw downstreamFailure();
            }
            Patient canonical = readPatient(patientId);
            if (!sameRegistration(canonical, submitted)) {
                throw new ApiException(HttpStatus.CONFLICT, "conflict",
                        "The OPD identifier is already assigned to a different Patient.");
            }
            String clinicId = requireClinicScope(jwt, canonical);
            commands.completeAndAudit(subject, keyHash, patientId, clinicId);
            return canonical;
        } catch (ResourceNotFoundException exception) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "business-rule",
                    "The requested clinic Organization is not provisioned in FHIR.");
        } catch (BaseServerResponseException exception) {
            throw mapFhirException(exception);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw downstreamFailure();
        }
    }

    public Patient read(Jwt jwt, String patientId) {
        String subject = clinicScope.requireSubject(jwt);
        Patient patient = readPatient(patientId);
        String clinicId = requireClinicScope(jwt, patient);
        commands.recordRead(subject, patient.getIdElement().getIdPart(), clinicId);
        return patient;
    }

    private void requireOrganization(String clinicId) {
        try {
            fhir.read().resource(Organization.class).withId("Organization/" + clinicId).execute();
        } catch (ResourceNotFoundException exception) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "business-rule",
                    "The requested clinic Organization is not provisioned in FHIR.");
        } catch (BaseServerResponseException exception) {
            throw downstreamFailure();
        } catch (RuntimeException exception) {
            throw downstreamFailure();
        }
    }

    private Patient readPatient(String patientId) {
        try {
            return fhir.read().resource(Patient.class).withId("Patient/" + patientId).execute();
        } catch (ResourceNotFoundException exception) {
            throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "The Patient does not exist.");
        } catch (BaseServerResponseException exception) {
            throw downstreamFailure();
        } catch (RuntimeException exception) {
            throw downstreamFailure();
        }
    }

    private Patient buildPatient(MotherRegistrationRequest request, String opd) {
        Patient patient = new Patient().setActive(true);
        patient.addIdentifier(new Identifier().setSystem(opdSystem).setValue(opd));
        var name = patient.addName().setFamily(request.familyName());
        request.givenNames().forEach(name::addGiven);
        if (request.birthDate() != null) {
            patient.setBirthDate(java.sql.Date.valueOf(request.birthDate()));
        }
        if (request.gender() != null) {
            patient.setGender(Enumerations.AdministrativeGender.fromCode(request.gender()));
        }
        if (request.phone() != null && !request.phone().isBlank()) {
            patient.addTelecom().setSystem(ContactPoint.ContactPointSystem.PHONE).setValue(request.phone());
        }
        patient.setManagingOrganization(new Reference("Organization/" + request.clinicId()));
        return patient;
    }

    private boolean sameRegistration(Patient actual, Patient submitted) {
        if (actual.getName().isEmpty() || actual.getNameFirstRep().getFamily() == null) {
            return false;
        }
        List<String> actualGiven = actual.getNameFirstRep().getGiven().stream().map(value -> value.getValue()).toList();
        List<String> submittedGiven = submitted.getNameFirstRep().getGiven().stream().map(value -> value.getValue()).toList();
        String actualPhone = actual.getTelecom().stream().filter(point -> point.getSystem() == ContactPoint.ContactPointSystem.PHONE)
                .map(ContactPoint::getValue).findFirst().orElse(null);
        String submittedPhone = submitted.getTelecom().stream().filter(point -> point.getSystem() == ContactPoint.ContactPointSystem.PHONE)
                .map(ContactPoint::getValue).findFirst().orElse(null);
        return actual.getIdentifier().stream().anyMatch(identifier -> opdSystem.equals(identifier.getSystem())
                        && submitted.getIdentifier().stream().anyMatch(expected -> expected.getValue().equals(identifier.getValue())))
                && actual.getManagingOrganization() != null
                && submitted.getManagingOrganization().getReference().equals(actual.getManagingOrganization().getReference())
                && actual.getNameFirstRep().getFamily().equals(submitted.getNameFirstRep().getFamily())
                && actualGiven.equals(submittedGiven)
                && java.util.Objects.equals(actual.getBirthDateElement().getValueAsString(),
                        submitted.getBirthDateElement().getValueAsString())
                && actual.getGender() == submitted.getGender()
                && actual.getActive() == submitted.getActive()
                && java.util.Objects.equals(actualPhone, submittedPhone);
    }

    private String requireClinicScope(Jwt jwt, Patient patient) {
        String reference = patient.hasManagingOrganization() ? patient.getManagingOrganization().getReference() : null;
        if (reference == null || !reference.startsWith("Organization/")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "The Patient has no authorized clinic scope.");
        }
        String clinicId = reference.substring("Organization/".length());
        clinicScope.requireClinic(jwt, clinicId);
        return clinicId;
    }

    private ApiException mapFhirException(BaseServerResponseException exception) {
        if (exception.getStatusCode() == 400 || exception.getStatusCode() == 422) {
            return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "invalid",
                    "The FHIR server rejected the Patient resource.");
        }
        if (exception.getStatusCode() == 409 || exception.getStatusCode() == 412) {
            return new ApiException(HttpStatus.CONFLICT, "conflict",
                    "The OPD identifier conflicts with an existing FHIR resource.");
        }
        return downstreamFailure();
    }

    private ApiException downstreamFailure() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "exception", "The FHIR service could not complete the request.");
    }
}
