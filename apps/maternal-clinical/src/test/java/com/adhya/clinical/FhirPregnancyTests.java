package com.adhya.clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class FhirPregnancyTests {
    private final FhirAdapter adapter = new FhirAdapter(mock(FhirStore.class), new ObjectMapper());

    @Test
    void mapsEddAndRiskFactorsToEpisodeAndConditionResources() {
        var episode = adapter.pregnancy(
            "pregnancy-id", "mother-id", "2026-01-01", "2026-10-08",
            java.util.List.of("pregnancy-risk-pregnancy-id-0"));

        assertThat(episode.path("period").path("start").asText()).isEqualTo("2026-01-01");
        assertThat(episode.path("period").path("end").asText()).isEqualTo("2026-10-08");
        assertThat(episode.path("diagnosis").path(0).path("role").path("text").asText())
            .isEqualTo("Pregnancy risk factor");
        assertThat(episode.path("diagnosis").path(0).path("condition").path("reference").asText())
            .isEqualTo("Condition/pregnancy-risk-pregnancy-id-0");

        var condition = adapter.pregnancyRiskFactor(
            "pregnancy-id", "mother-id", 0, "Gestational diabetes");
        assertThat(condition.path("resourceType").asText()).isEqualTo("Condition");
        assertThat(condition.path("subject").path("reference").asText())
            .isEqualTo("Patient/mother-mother-id");
        assertThat(condition.path("code").path("text").asText()).isEqualTo("Gestational diabetes");
        assertThat(condition.path("category").path(0).path("text").asText())
            .isEqualTo("Pregnancy risk factor");
    }
}
