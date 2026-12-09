package org.adhya.maternal.registration;

public record RegistrationCommand(String opdIdentifier, String fhirPatientId, boolean completed) {
}
