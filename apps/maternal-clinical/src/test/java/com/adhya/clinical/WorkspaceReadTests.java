package com.adhya.clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkspaceReadTests {
    @Autowired MockMvc mvc;
    @Autowired MemoryFhirStore fhir;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @MockitoBean ClinicalActorContext actors;

    @BeforeEach
    void doctor() {
        fhir.clear();
        db.update("DELETE FROM clinical_outbox");
        db.update("DELETE FROM clinical_command");
        db.update("DELETE FROM clinical_opd");
        db.update("DELETE FROM clinical_index");
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-1", "Dr Synthetic", "DOCTOR", "Clinic A", ""));
    }

    @Test
    void portalSummaryReadsTheFhirRecord() throws Exception {
        MvcResult created = postJson("/api/v1/patients/mothers", "mother-key-1",
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-1\"}");
        String motherId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        MvcResult pregnancy = postJson("/api/v1/patients/mothers/" + motherId + "/pregnancies", "pregnancy-key-1",
            "{\"lmp\":\"2026-01-01\",\"risk\":\"HIGH\"}");
        String pregnancyId = json.readTree(pregnancy.getResponse().getContentAsString()).path("id").asText();
        postJson("/api/v1/pregnancies/" + pregnancyId + "/observations", "observation-key-1",
            "{\"date\":\"2026-04-01\",\"type\":\"Weight\",\"value\":\"62.5\",\"unit\":\"kg\"}");

        mvc.perform(get("/api/v1/portal/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.clinical.mothers[0].name").value("Synthetic Mother"))
            .andExpect(jsonPath("$.clinical.pregnancies[0].risk").value("HIGH"))
            .andExpect(jsonPath("$.clinical.registrationsByMonth[0].count").value(1));
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_record", Integer.class)).isZero();

        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "mother-1", "Synthetic Mother", "PATIENT", "Clinic A", motherId));
        mvc.perform(get("/api/v1/portal/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.clinical.weightTrend[0].week").value(12))
            .andExpect(jsonPath("$.clinical.weightTrend[0].weight").value(62.5));

        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-2", "Dr Other", "DOCTOR", "Clinic B", ""));
        mvc.perform(get("/api/v1/portal/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.clinical.mothers.length()").value(0));
    }

    @Test
    void clinicCreateWritesOrganizationAndLocationOnce() throws Exception {
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "admin-1", "Synthetic Admin", "ADMIN", "Clinic A", ""));
        String body = "{\"name\":\"Synthetic MOH\",\"district\":\"Colombo\",\"type\":\"MOH clinic\",\"address\":\"1 Test Lane\",\"phone\":\"0110000000\",\"lead\":\"Dr Synthetic\"}";
        postJson("/api/v1/admin/clinics", "clinic-key-1", body);
        postJson("/api/v1/admin/clinics", "clinic-key-1", body);
        mvc.perform(post("/api/v1/admin/clinics").header("Idempotency-Key", "clinic-key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("Synthetic MOH", "Other MOH")))
            .andExpect(status().isConflict());
        assertThat(count("Organization")).isEqualTo(1);
        assertThat(count("Location")).isEqualTo(1);
        assertThat(count("Provenance")).isEqualTo(2);
        ObjectNode organization = fhir.saved().stream().filter(resource -> "Organization".equals(resource.path("resourceType").asText())).findFirst().orElseThrow();
        assertThat(organization.path("meta").path("source").asText()).startsWith("urn:adhya:maternal-clinical:");
        assertThat(fhir.saved().stream().filter(resource -> "Provenance".equals(resource.path("resourceType").asText()))
            .allMatch(resource -> resource.path("target").path(0).path("reference").asText().startsWith("Organization/")
                || resource.path("target").path(0).path("reference").asText().startsWith("Location/"))).isTrue();

        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-1", "Dr Synthetic", "DOCTOR", "Clinic A", ""));
        mvc.perform(post("/api/v1/admin/clinics").header("Idempotency-Key", "clinic-key-2")
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
    }

    @Test
    void reportCountsComeFromFhir() throws Exception {
        MvcResult created = postJson("/api/v1/patients/mothers", "mother-key-2",
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-2\"}");
        String motherId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        postJson("/api/v1/patients/mothers/" + motherId + "/pregnancies", "pregnancy-key-2",
            "{\"lmp\":\"2026-02-01\",\"risk\":\"HIGH\"}");
        var appointment = json.createObjectNode().put("resourceType", "Appointment").put("id", "appointment-1").put("status", "fulfilled");
        appointment.putObject("meta").putArray("tag").addObject()
            .put("system", "https://example.test/adhya/clinic").put("code", "Clinic A");
        fhir.transaction(json.createArrayNode().add(appointment));

        mvc.perform(get("/api/v1/reports/clinic-summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.mothers").value(1))
            .andExpect(jsonPath("$.highRisk").value(1))
            .andExpect(jsonPath("$.completedVisits").value(1))
            .andExpect(jsonPath("$.deliveries").value(0));
    }

    @Test
    void clinicAssignmentUsesTheFhirIndex() throws Exception {
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "admin-1", "Synthetic Admin", "ADMIN", "Clinic A", ""));
        postJson("/api/v1/admin/clinics", "clinic-key-assign",
            "{\"name\":\"Clinic A\",\"district\":\"Colombo\",\"type\":\"MOH clinic\",\"address\":\"1 Test Lane\",\"phone\":\"0110000000\",\"lead\":\"Dr Synthetic\"}");
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-1", "Dr Synthetic", "DOCTOR", "Clinic A", ""));
        MvcResult created = postJson("/api/v1/patients/mothers", "mother-key-assign",
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-9\"}");
        String motherId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        mvc.perform(get("/api/v1/internal/workspace/assignment").param("clinic", "Clinic A").param("opd", "OPD-9"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.patientId").value(motherId));
        mvc.perform(get("/api/v1/internal/workspace/assignment").param("clinic", "Missing Clinic"))
            .andExpect(status().isNotFound());
    }

    @Test
    void healthChecksThePlatformDependencies() throws Exception {
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "admin-1", "Synthetic Admin", "ADMIN", "Clinic A", ""));
        mvc.perform(get("/api/v1/admin/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.iam").value("online"))
            .andExpect(jsonPath("$.clinical").value("online"))
            .andExpect(jsonPath("$.operations").value("online"))
            .andExpect(jsonPath("$.kafka").value("not-checked"));
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-1", "Dr Synthetic", "DOCTOR", "Clinic A", ""));
        mvc.perform(get("/api/v1/admin/health")).andExpect(status().isForbidden());
    }

    private MvcResult postJson(String path, String key, String body) throws Exception {
        return mvc.perform(post(path).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andReturn();
    }

    private long count(String type) {
        return fhir.saved().stream().filter(resource -> type.equals(resource.path("resourceType").asText())).count();
    }
}
