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
    void createsPregnancyWithCalculatedEddAndRiskConditions() throws Exception {
        String motherId = postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P1\"}",
            "mother-pregnancy-1").getResponse().getHeader("Location");
        motherId = json.readTree(postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P1\"}",
            "mother-pregnancy-1").getResponse().getContentAsString()).path("id").asText();

        String lmp = "2026-01-01";
        String body = "{\"lmp\":\"" + lmp + "\",\"gravida\":2,\"para\":1,"
            + "\"riskFactors\":[\"Gestational diabetes\",\"Hypertension\"]}";

        MvcResult created = mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.edd").value("2026-10-08"))
            .andExpect(jsonPath("$.data.riskFactors[0]").value("Gestational diabetes"))
            .andExpect(jsonPath("$.data.riskFactors[1]").value("Hypertension"))
            .andExpect(jsonPath("$.data.gestationalAge").exists())
            .andExpect(jsonPath("$.data.trimester").exists())
            .andReturn();

        String pregnancyId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        ObjectNode episode = fhir.read("EpisodeOfCare", "pregnancy-" + pregnancyId);
        assertThat(episode.path("period").path("start").asText()).isEqualTo(lmp);
        assertThat(episode.path("period").path("end").asText()).isEqualTo("2026-10-08");
        assertThat(episode.path("diagnosis").size()).isEqualTo(2);
        assertThat(fhir.saved().stream().filter(r -> "Condition".equals(r.path("resourceType").asText())).count())
            .isEqualTo(2);
        assertThat(episode.path("extension").toString()).doesNotContain("gestationalAge");
        assertThat(episode.path("extension").toString()).doesNotContain("trimester");
    }

    @Test
    void rejectsFutureLmpAndDoesNotWrite() throws Exception {
        String motherId = postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P2\"}",
            "mother-pregnancy-2").getResponse().getContentAsString();
        motherId = json.readTree(motherId).path("id").asText();

        mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-future-lmp")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2099-01-01\",\"gravida\":1,\"para\":0,\"riskFactors\":[]}"))
            .andExpect(status().isBadRequest());

        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='pregnancy'", Integer.class)).isZero();
    }

    @Test
    void rejectsParaGreaterThanGravida() throws Exception {
        String motherId = json.readTree(postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P3\"}",
            "mother-pregnancy-3").getResponse().getContentAsString()).path("id").asText();

        mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-bad-parity")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2026-01-01\",\"gravida\":1,\"para\":2,\"riskFactors\":[]}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMoreThanTenRiskFactors() throws Exception {
        String motherId = json.readTree(postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P4\"}",
            "mother-pregnancy-4").getResponse().getContentAsString()).path("id").asText();
        String risks = "[\"R1\",\"R2\",\"R3\",\"R4\",\"R5\",\"R6\",\"R7\",\"R8\",\"R9\",\"R10\",\"R11\"]";

        mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-too-many-risks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2026-01-01\",\"gravida\":1,\"para\":0,\"riskFactors\":" + risks + "}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void wrongClinicCannotCreatePregnancy() throws Exception {
        String motherId = json.readTree(postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P5\"}",
            "mother-pregnancy-5").getResponse().getContentAsString()).path("id").asText();
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-2", "Dr Other", "DOCTOR", "Clinic B", ""));

        mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-wrong-clinic")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2026-01-01\",\"gravida\":1,\"para\":0,\"riskFactors\":[]}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void acceptsExplicitEddAndReadsDerivedValues() throws Exception {
        String motherId = json.readTree(postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P6\"}",
            "mother-pregnancy-6").getResponse().getContentAsString()).path("id").asText();

        MvcResult created = mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-explicit-edd")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2026-01-01\",\"edd\":\"2026-10-10\",\"gravida\":3,\"para\":2,"
                    + "\"riskFactors\":[\"Anaemia\"]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.edd").value("2026-10-10"))
            .andExpect(jsonPath("$.data.riskFactors[0]").value("Anaemia"))
            .andReturn();

        String pregnancyId = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lmp").value("2026-01-01"))
            .andExpect(jsonPath("$.data.edd").value("2026-10-10"))
            .andExpect(jsonPath("$.data.gravida").value(3))
            .andExpect(jsonPath("$.data.para").value(2))
            .andExpect(jsonPath("$.data.riskFactors[0]").value("Anaemia"))
            .andExpect(jsonPath("$.data.gestationalAge").exists())
            .andExpect(jsonPath("$.data.trimester").exists());
    }

    @Test
    void rejectsMissingLmpAndEddBeforeLmpWithoutWrites() throws Exception {
        String motherId = json.readTree(postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-P7\"}",
            "mother-pregnancy-7").getResponse().getContentAsString()).path("id").asText();

        mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-missing-lmp")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"gravida\":1,\"para\":0,\"riskFactors\":[]}"))
            .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", "pregnancy-edd-before-lmp")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2026-01-10\",\"edd\":\"2026-01-09\",\"gravida\":1,\"para\":0,\"riskFactors\":[]}"))
            .andExpect(status().isBadRequest());

        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='pregnancy'", Integer.class)).isZero();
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
