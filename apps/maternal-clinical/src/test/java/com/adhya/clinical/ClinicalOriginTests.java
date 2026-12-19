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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ClinicalOriginTests {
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
    void repeatedMotherCreateKeepsOneFhirPatientAndProvenance() throws Exception {
        String body = "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-1\"}";
        MvcResult created = postMother(body, "mother-key-1");
        postMother(body, "mother-key-1");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        mvc.perform(get("/api/v1/patients/mothers/" + id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("Synthetic Mother"))
            .andExpect(jsonPath("$.fhirReference").value("Patient/mother-" + id));

        assertThat(db.queryForObject("SELECT count(*) FROM clinical_record", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_command WHERE request_id='mother-key-1'", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='mother'", Integer.class)).isEqualTo(1);
        assertThat(fhir.size()).isEqualTo(2);

        ObjectNode patient = fhir.read("Patient", "mother-" + id);
        assertThat(patient.path("meta").path("source").asText()).isEqualTo("urn:adhya:maternal-clinical:mother-key-1");
        ObjectNode provenance = fhir.read("Provenance", "provenance-mother-" + id);
        assertThat(provenance.path("target").path(0).path("reference").asText()).isEqualTo("Patient/mother-" + id);
        assertThat(provenance.path("agent").path(0).path("who").path("reference").asText()).isEqualTo("Practitioner/doc-1");
        assertThat(provenance.path("entity").path(0).path("what").path("reference").asText())
            .isEqualTo("urn:adhya:maternal-clinical:mother-key-1");
    }

    @Test
    void differentBodyForTheSameKeyConflicts() throws Exception {
        postMother("{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-2\"}", "mother-key-2");
        mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", "mother-key-2")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Other Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-2\"}"))
            .andExpect(status().isConflict());
        assertThat(fhir.saved().stream().filter(resource -> "Patient".equals(resource.path("resourceType").asText())).count())
            .isEqualTo(1);
    }

    @Test
    void motherCannotRegisterAPatient() throws Exception {
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "mother-1", "Synthetic Mother", "PATIENT", "Clinic A", "mother-1"));
        mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", "mother-key-3")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-3\"}"))
            .andExpect(status().isForbidden());
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index", Integer.class)).isZero();
    }

    @Test
    void anotherClinicCannotReadTheMother() throws Exception {
        MvcResult created = postMother("{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-4\"}", "mother-key-4");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-2", "Dr Other", "DOCTOR", "Clinic B", ""));
        mvc.perform(get("/api/v1/patients/mothers/" + id)).andExpect(status().isForbidden());
    }

    @Test
    void postpartumVisitsRequireDeliveryAndPersistWithFHIRProvenance() throws Exception {
        String pregnancyId = createPregnancy();
        mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/postpartum-visits")
                .header("Idempotency-Key", "postpartum-before-birth")
                .contentType(MediaType.APPLICATION_JSON)
                .content(postpartumBody("2024-06-04", 5)))
            .andExpect(status().isConflict());

        recordDelivery(pregnancyId);
        String body = postpartumBody("2024-06-04", 5);
        MvcResult created = postPostpartum(pregnancyId, body, "postpartum-key-1");
        postPostpartum(pregnancyId, body, "postpartum-key-1");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/postpartum-visits"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].data.dayAfterBirth").value(3))
            .andExpect(jsonPath("$[0].data.provider").value("Dr Synthetic"))
            .andExpect(jsonPath("$[0].fhirReference").value("Encounter/postpartum-visit-" + id));

        ObjectNode encounter = fhir.read("Encounter", "postpartum-visit-" + id);
        assertThat(encounter.path("type").path(0).path("text").asText()).isEqualTo("Postpartum visit");
        assertThat(encounter.path("episodeOfCare").path(0).path("reference").asText())
            .isEqualTo("EpisodeOfCare/pregnancy-" + pregnancyId);
        assertThat(fhir.read("Provenance", "provenance-postpartum-visit-" + id)).isNotNull();
        assertThat(db.queryForObject(
            "SELECT count(*) FROM clinical_outbox WHERE event_type='clinical.postpartum.recorded.v1'",
            Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject(
            "SELECT count(*) FROM clinical_command WHERE request_id='postpartum-key-1'",
            Integer.class)).isEqualTo(1);
    }

    @Test
    void postpartumVisitRejectsDatesBeforeBirthAndOutOfRangeEpdsScores() throws Exception {
        String pregnancyId = createPregnancy();
        recordDelivery(pregnancyId);

        mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/postpartum-visits")
                .header("Idempotency-Key", "postpartum-before-date")
                .contentType(MediaType.APPLICATION_JSON)
                .content(postpartumBody("2024-05-31", 5)))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/postpartum-visits")
                .header("Idempotency-Key", "postpartum-invalid-epds")
                .contentType(MediaType.APPLICATION_JSON)
                .content(postpartumBody("2024-06-04", 31)))
            .andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='postpartum-visit'", Integer.class))
            .isZero();
    }

    @Test
    void postpartumVisitsRequireClinicScopedProviderAccess() throws Exception {
        String pregnancyId = createPregnancy();
        recordDelivery(pregnancyId);

        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-2", "Dr Other", "DOCTOR", "Clinic B", ""));
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/postpartum-visits"))
            .andExpect(status().isForbidden());

        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "mother-1", "Synthetic Mother", "PATIENT", "Clinic A", "mother-1"));
        mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/postpartum-visits")
                .header("Idempotency-Key", "postpartum-unauthorized")
                .contentType(MediaType.APPLICATION_JSON)
                .content(postpartumBody("2024-06-04", 5)))
            .andExpect(status().isForbidden());
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='postpartum-visit'", Integer.class))
            .isZero();
    }

    private String createPregnancy() throws Exception {
        MvcResult createdMother = postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P\"}", "mother-postpartum");
        String motherId = json.readTree(createdMother.getResponse().getContentAsString()).path("id").asText();
        MvcResult createdPregnancy = mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-postpartum")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2024-01-01\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        return json.readTree(createdPregnancy.getResponse().getContentAsString()).path("id").asText();
    }

    private void recordDelivery(String pregnancyId) throws Exception {
        mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/delivery")
                .header("Idempotency-Key", "delivery-" + pregnancyId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"2024-06-01\",\"baby\":{\"sex\":\"F\",\"weightKg\":3.2}}"))
            .andExpect(status().isCreated());
    }

    private MvcResult postPostpartum(String pregnancyId, String body, String key) throws Exception {
        return mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/postpartum-visits")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andReturn();
    }

    private String postpartumBody(String date, int epds) {
        return "{\"date\":\"" + date + "\",\"bp\":\"118/76\",\"temperatureC\":36.8,"
            + "\"uterus\":\"Firm\",\"lochia\":\"Normal\",\"breastfeeding\":\"Exclusive\","
            + "\"epds\":" + epds + ",\"contraception\":\"Discussed\"}";
    }

    private MvcResult postMother(String body, String key) throws Exception {
        return mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.opd").exists())
            .andReturn();
    }
}
