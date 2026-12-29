package com.adhya.clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FhirObservationTests {
    @Test
    void mapsObservationAndEncounterReferencesAndQuantities() {
        FhirAdapter adapter = new FhirAdapter(mock(FhirStore.class), new ObjectMapper());
        var encounter = adapter.observationEncounter("reading-1", "mother-1", "pregnancy-1");
        var observation = adapter.observation("reading-1", "mother-1", "encounter-reading-1",
            "8480-6", "Systolic blood pressure", new BigDecimal("120"), "mm[Hg]",
            LocalDate.parse("2026-12-01"), true, "iam-user-1");

        assertThat(encounter.path("status").asText()).isEqualTo("finished");
        assertThat(encounter.path("class").path("code").asText()).isEqualTo("AMB");
        assertThat(encounter.path("episodeOfCare").path(0).path("reference").asText())
            .isEqualTo("EpisodeOfCare/pregnancy-pregnancy-1");
        assertThat(observation.path("subject").path("reference").asText()).isEqualTo("Patient/mother-mother-1");
        assertThat(observation.path("encounter").path("reference").asText()).isEqualTo("Encounter/encounter-reading-1");
        assertThat(observation.path("code").path("coding").path(0).path("system").asText())
            .isEqualTo("http://loinc.org");
        assertThat(observation.path("code").path("coding").path(0).path("code").asText()).isEqualTo("8480-6");
        assertThat(observation.path("valueQuantity").path("value").decimalValue()).isEqualByComparingTo("120");
        assertThat(observation.path("valueQuantity").path("unit").asText()).isEqualTo("mm[Hg]");
        assertThat(observation.path("valueQuantity").path("system").asText())
            .isEqualTo("http://unitsofmeasure.org");
        assertThat(observation.path("valueQuantity").path("code").asText()).isEqualTo("mm[Hg]");
        assertThat(observation.has("valueString")).isFalse();
        assertThat(observation.path("performer").path(0).path("identifier").path("system").asText())
            .isEqualTo(FhirAdapter.IAM_USER);
        assertThat(observation.path("performer").path(0).path("identifier").path("value").asText())
            .isEqualTo("iam-user-1");
        assertThat(observation.path("performer").path(0).has("reference")).isFalse();
        assertThat(observation.path("interpretation").path(0).path("coding").path(0).path("code").asText())
            .isEqualTo("A");
    }

    @Test
    void commitsEncounterAndObservationInOneFhirTransaction() {
        FhirStore store = mock(FhirStore.class);
        FhirAdapter adapter = new FhirAdapter(store, new ObjectMapper());
        var encounter = adapter.observationEncounter("reading-2", "mother-1", "pregnancy-1");
        var observation = adapter.observation("reading-2", "mother-1", "encounter-reading-2",
            "8480-6", null, new BigDecimal("120"), "mm[Hg]",
            LocalDate.parse("2026-12-01"), false, "iam-user-1");

        adapter.commit("reading-request", "iam-user-1", "Clinic A", "hash", encounter, observation);

        ArgumentCaptor<ArrayNode> batch = ArgumentCaptor.forClass(ArrayNode.class);
        verify(store).transaction(batch.capture());
        assertThat(batch.getValue()).hasSize(4);
        assertThat(batch.getValue().findValuesAsText("resourceType"))
            .contains("Encounter", "Observation", "Provenance");
    }
}
