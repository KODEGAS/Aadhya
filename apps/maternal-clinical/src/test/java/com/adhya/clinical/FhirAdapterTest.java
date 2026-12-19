package com.adhya.clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class FhirAdapterTest {
    private final FhirAdapter adapter = new FhirAdapter(mock(FhirStore.class), new ObjectMapper());

    @Test
    void mapsMotherDemographicsClinicAndIAMPractitionerIdentifier() {
        var patient = adapter.patient(
            "mother-id", "Synthetic Mother", "1990-01-01", "OPD-1", "Galle", "clinic-1", "iam-midwife-1");

        assertThat(patient.path("address").path(0).path("district").asText()).isEqualTo("Galle");
        assertThat(patient.path("managingOrganization").path("identifier").path("system").asText())
            .isEqualTo(FhirAdapter.SYSTEM + "clinic");
        assertThat(patient.path("managingOrganization").path("identifier").path("value").asText())
            .isEqualTo("clinic-1");
        assertThat(patient.path("generalPractitioner").path(0).path("identifier").path("system").asText())
            .isEqualTo(FhirAdapter.SYSTEM + "iam-user");
        assertThat(patient.path("generalPractitioner").path(0).path("identifier").path("value").asText())
            .isEqualTo("iam-midwife-1");
        assertThat(patient.path("generalPractitioner").path(0).has("reference")).isFalse();
    }

    @Test
    void mapsBloodGroupAsLoincObservation() {
        var observation = adapter.bloodGroupObservation("mother-id", "AB+");

        assertThat(observation.path("resourceType").asText()).isEqualTo("Observation");
        assertThat(observation.path("status").asText()).isEqualTo("final");
        assertThat(observation.path("subject").path("reference").asText()).isEqualTo("Patient/mother-mother-id");
        assertThat(observation.path("code").path("coding").path(0).path("system").asText())
            .isEqualTo("http://loinc.org");
        assertThat(observation.path("code").path("coding").path(0).path("code").asText()).isEqualTo("882-1");
        assertThat(observation.path("valueCodeableConcept").path("text").asText()).isEqualTo("AB+");
    }
}
