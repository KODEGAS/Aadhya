package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.ClinicalRecords.Record;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DemoApiPostpartumTest {
    private final Actor actor = new Actor("doctor-1", "Dr Synthetic", "DOCTOR", "Clinic A", "");
    private final ActorContext actors = mock(ActorContext.class);
    private final ClinicalRecords records = mock(ClinicalRecords.class);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private DemoApi api;

    @BeforeEach
    void setUp() {
        when(actors.identity(any())).thenReturn(actor);
        when(records.require(eq("pregnancies"), eq("pregnancy-1"))).thenReturn(
            new Record("pregnancies", "pregnancy-1", "mother-1", null, instance.objectNode(), 1));
        api = new DemoApi(actors, records, mock(CareOperations.class), mock(DemoEventWorker.class),
            new FhirAdapter("http://127.0.0.1:9090/fhir/r4"));
    }

    @Test
    void derivesDaysAfterBirthFromTheRecordedDeliveryAndVisitDates() {
        LocalDate visitDate = LocalDate.now(java.time.ZoneId.of("Asia/Colombo")).minusDays(1);
        LocalDate deliveryDate = visitDate.minusDays(3);
        when(records.find("deliveries", "pregnancy-1")).thenReturn(
            new Record("deliveries", "pregnancy-1", "mother-1", null,
                instance.objectNode().put("date", deliveryDate.toString()), 1));
        when(records.save(any(), any(), eq(actor), eq("CREATE"), any(), eq(true)))
            .thenAnswer(invocation -> invocation.getArgument(1));

        var saved = api.clinicalEntry("pregnancy-1", "postpartum-visits", visit(visitDate, 5), request);

        assertThat(saved.path("dayAfterBirth").asLong())
            .isEqualTo(ChronoUnit.DAYS.between(deliveryDate, visitDate));
        assertThat(saved.path("provider").asText()).isEqualTo("Dr Synthetic");
    }

    @Test
    void rejectsPostpartumVisitsWithoutDeliveryAndOutOfRangeEpdsScores() {
        assertThatThrownBy(() ->
            api.clinicalEntry("pregnancy-1", "postpartum-visits",
                visit(LocalDate.now(java.time.ZoneId.of("Asia/Colombo")).minusDays(1), 5), request))
            .isInstanceOf(ApiProblem.class);

        when(records.find("deliveries", "pregnancy-1")).thenReturn(
            new Record("deliveries", "pregnancy-1", "mother-1", null,
                instance.objectNode().put("date", "2026-01-01"), 1));
        assertThatThrownBy(() ->
            api.clinicalEntry("pregnancy-1", "postpartum-visits",
                visit(LocalDate.now(java.time.ZoneId.of("Asia/Colombo")).minusDays(1), 31), request))
            .isInstanceOf(ApiProblem.class);
    }

    @Test
    void postpartumVisitsUseTheClinicalEventType() {
        assertThat(ClinicalRecords.eventName("postpartumVisits")).isEqualTo("clinical.postpartum.recorded");
    }

    private static com.fasterxml.jackson.databind.node.ObjectNode visit(LocalDate date, int epds) {
        return instance.objectNode().put("date", date.toString()).put("bp", "118/76")
            .put("temperatureC", 36.8).put("uterus", "Firm").put("lochia", "Normal")
            .put("breastfeeding", "Exclusive").put("epds", epds);
    }
}
