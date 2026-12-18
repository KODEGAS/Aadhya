package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FhirAdapterTest {
    private final FhirAdapter adapter = new FhirAdapter("http://127.0.0.1:9090/fhir/r4");

    @Test
    void growthIsAnObservationInTheChildCompartment() {
        var payload = instance.objectNode().put("date","2026-11-04").put("weightKg",10.2).put("heightCm",79.0);
        var observation = adapter.map("growth","growth-1","m1","c1",payload).get(0);
        assertThat(observation.path("resourceType").asText()).isEqualTo("Observation");
        assertThat(observation.at("/subject/reference").asText()).isEqualTo("Patient/child-c1");
        assertThat(observation.at("/valueQuantity/code").asText()).isEqualTo("kg");
        assertThat(observation.at("/component/0/valueQuantity/code").asText()).isEqualTo("cm");
    }

    @Test
    void childPatientAndCaregiverUseDistinctLogicalIdentifiers() {
        var payload = instance.objectNode().put("name","Demo child").put("motherName","Demo caregiver")
            .put("dob","2025-06-01").put("regNo","DEMO-CHDR-1").put("sex","F");
        var entities = adapter.map("children","c1","m1","c1",payload);
        assertThat(entities).hasSize(2);
        assertThat(entities.get(0).path("id").asText()).isEqualTo("child-c1");
        assertThat(entities.get(1).path("resourceType").asText()).isEqualTo("RelatedPerson");
        assertThat(entities.get(1).at("/identifier/0/value").asText()).isEqualTo("Patient/mother-m1");
    }

    @Test
    void scheduledAppointmentsAreBookingsAndUseExplicitOffset() {
        var payload = instance.objectNode().put("date","2026-11-04").put("time","09:30")
            .put("status","SCHEDULED").put("type","Demo visit");
        var appointment = adapter.map("appointments","a1","m1",null,payload).get(0);
        assertThat(appointment.path("resourceType").asText()).isEqualTo("Appointment");
        assertThat(appointment.path("status").asText()).isEqualTo("booked");
        assertThat(appointment.path("start").asText()).isEqualTo("2026-11-04T09:30:00+05:30");
        assertThat(appointment.path("end").asText()).isEqualTo("2026-11-04T10:00:00+05:30");
    }

    @Test
    void postpartumVisitsAreEncountersLinkedToTheirPregnancyEpisode() {
        var payload = instance.objectNode().put("date","2026-11-04").put("pregnancyId","pregnancy-1");

        var encounter = adapter.map("postpartumVisits","pp1","m1",null,payload).get(0);

        assertThat(encounter.path("resourceType").asText()).isEqualTo("Encounter");
        assertThat(encounter.at("/type/0/text").asText()).isEqualTo("Postpartum visit");
        assertThat(encounter.at("/episodeOfCare/0/reference").asText())
            .isEqualTo("EpisodeOfCare/pregnancy-pregnancy-1");
    }
}
