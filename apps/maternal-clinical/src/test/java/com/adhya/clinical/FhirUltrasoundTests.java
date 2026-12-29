package com.adhya.clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class FhirUltrasoundTests {
    private final FhirAdapter adapter = new FhirAdapter(mock(FhirStore.class), new ObjectMapper());
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void mapsUltrasoundReportMeasurementsAndEncounter() {
        ObjectNode input = mapper.createObjectNode()
            .put("type", "growth").put("date", "2026-12-01")
            .put("findings", "Synthetic findings");
        input.putArray("measurements")
            .addObject().put("key", "fhr").put("text", "Fetal heart rate").put("unit", "/min");

        var encounter = adapter.ultrasoundEncounter("reading-1", "mother-1", "pregnancy-1");
        var report = adapter.ultrasound("reading-1", "mother-1", "pregnancy-1",
            "encounter-reading-1", "iam-user-1", input);
        adapter.attachRecord(report, input);
        var fhr = adapter.ultrasoundMeasurement("reading-1", "mother-1",
            "encounter-reading-1", "iam-user-1", "2026-12-01",
            "fhr", "Fetal heart rate", new BigDecimal("140"), "/min", null);

        assertThat(encounter.path("status").asText()).isEqualTo("finished");
        assertThat(encounter.path("class").path("code").asText()).isEqualTo("AMB");
        assertThat(encounter.path("episodeOfCare").path(0).path("reference").asText())
            .isEqualTo("EpisodeOfCare/pregnancy-pregnancy-1");
        assertThat(report.path("status").asText()).isEqualTo("final");
        assertThat(report.path("category").path(0).path("coding").path(0).path("code").asText())
            .isEqualTo("US");
        assertThat(report.path("code").path("text").asText()).isEqualTo("Obstetric ultrasound");
        assertThat(report.path("conclusion").asText()).isEqualTo("Synthetic findings");
        assertThat(report.path("encounter").path("reference").asText())
            .isEqualTo("Encounter/encounter-reading-1");
        assertThat(report.path("result").path(0).path("reference").asText())
            .isEqualTo("Observation/ultrasound-reading-1-fhr");
        assertThat(report.path("performer").path(0).path("actor").path("identifier").path("value").asText())
            .isEqualTo("iam-user-1");
        assertThat(report.path("extension").isArray()).isTrue();

        assertThat(fhr.path("valueQuantity").path("value").decimalValue()).isEqualByComparingTo("140");
        assertThat(fhr.path("valueQuantity").path("unit").asText()).isEqualTo("/min");
        assertThat(fhr.path("valueQuantity").path("system").asText())
            .isEqualTo("http://unitsofmeasure.org");
        assertThat(fhr.path("encounter").path("reference").asText())
            .isEqualTo("Encounter/encounter-reading-1");
        assertThat(fhr.path("performer").path(0).path("identifier").path("value").asText())
            .isEqualTo("iam-user-1");
    }

    @Test
    void mapsPresentationAndPlacentaAsStringObservations() {
        var presentation = adapter.ultrasoundMeasurement("reading-2", "mother-2",
            "encounter-reading-2", "iam-user-2", "2026-12-01",
            "presentation", "Fetal presentation", null, null, "cephalic");
        var placenta = adapter.ultrasoundMeasurement("reading-2", "mother-2",
            "encounter-reading-2", "iam-user-2", "2026-12-01",
            "placenta", "Placenta position", null, null, "anterior");

        assertThat(presentation.path("valueString").asText()).isEqualTo("cephalic");
        assertThat(presentation.has("valueQuantity")).isFalse();
        assertThat(placenta.path("valueString").asText()).isEqualTo("anterior");
        assertThat(placenta.has("valueQuantity")).isFalse();
    }

    @Test
    void ultrasoundExtensionIsAlwaysAnArray() {
        ObjectNode input = mapper.createObjectNode()
            .put("date", "2026-12-01").put("findings", "Synthetic findings");
        var report = adapter.ultrasound("reading-3", "mother-3", "pregnancy-3",
            "encounter-reading-3", "iam-user-3", input);
        adapter.attachRecord(report, input);
        adapter.attachRecord(report, input);

        assertThat(report.path("extension").isArray()).isTrue();
        assertThat(report.path("extension").size()).isEqualTo(2);
    }
}
