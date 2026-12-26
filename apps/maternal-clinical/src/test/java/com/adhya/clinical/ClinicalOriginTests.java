package com.adhya.clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
        assertThat(provenance.path("agent").path(0).path("who").path("identifier").path("value").asText()).isEqualTo("doc-1");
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
    void growthCorrectionKeepsOneObservationAndAddsProvenance() throws Exception {
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "phm-1", "Synthetic Midwife", "MIDWIFE", "Clinic A", ""));
        MvcResult child = mvc.perform(post("/api/v1/children")
                .header("Idempotency-Key", "child-key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Synthetic Child\",\"dob\":\"2024-01-01\",\"sex\":\"F\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String childId = json.readTree(child.getResponse().getContentAsString()).path("id").asText();
        MvcResult growth = mvc.perform(post("/api/v1/children/" + childId + "/growth")
                .header("Idempotency-Key", "growth-key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"2024-06-01\",\"weightKg\":6.4,\"method\":\"RECUMBENT\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String growthId = json.readTree(growth.getResponse().getContentAsString()).path("id").asText();
        mvc.perform(patch("/api/v1/children/" + childId + "/growth/" + growthId)
                .header("Idempotency-Key", "growth-fix-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"2024-06-01\",\"weightKg\":6.6,\"version\":1,\"reason\":\"Corrected synthetic weight\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.weightKg").value(6.6))
            .andExpect(jsonPath("$.lastCorrectionReason").value("Corrected synthetic weight"));
        String observationId = "growth-" + growthId;
        assertThat(fhir.read("Observation", observationId)).isNotNull();
        assertThat(fhir.read("Provenance", "provenance-" + observationId)).isNotNull();
        assertThat(fhir.saved()).anyMatch(resource -> "Provenance".equals(resource.path("resourceType").asText())
            && "Corrected synthetic weight".equals(resource.path("reason").path(0).path("text").asText()));
        assertThat(fhir.saved().stream().filter(resource -> "Observation".equals(resource.path("resourceType").asText())).count())
            .isEqualTo(1);
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_record", Integer.class)).isZero();
    }

    @Test
    void registrationKeepsThePatientFromDelivery() throws Exception {
        MvcResult mother = postMother("""
            {"name":"Synthetic Mother","dob":"1990-01-01","opd":"M3-REGISTRY"}
            """, "registry-mother");
        String maternalId = json.readTree(mother.getResponse().getContentAsString()).path("id").asText();
        MvcResult episode = mvc.perform(post("/api/v1/patients/mothers/" + maternalId + "/pregnancies")
                .header("Idempotency-Key", "registry-episode")
                .contentType(MediaType.APPLICATION_JSON).content("{\"lmp\":\"2024-01-01\"}"))
            .andExpect(status().isCreated()).andReturn();
        String pregnancyId = json.readTree(episode.getResponse().getContentAsString()).path("id").asText();
        MvcResult delivery = mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/delivery")
                .header("Idempotency-Key", "registry-delivery").contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"date":"2024-10-01","baby":{"name":"Synthetic Child","sex":"F","weightKg":3.1}}
                    """))
            .andExpect(status().isCreated()).andReturn();
        String childId = json.readTree(delivery.getResponse().getContentAsString()).path("data").path("childId").asText();
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "phm-registry", "Synthetic Midwife", "MIDWIFE", "Clinic A", ""));
        String registration = """
            {"existingChildId":"%s","motherId":"%s","name":"Synthetic Child",
             "dob":"2024-10-01","sex":"F","regNo":"CHDR-REGISTRY"}
            """.formatted(childId, maternalId);
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/v1/children").header("Idempotency-Key", "registry-complete")
                    .contentType(MediaType.APPLICATION_JSON).content(registration))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(childId))
                .andExpect(jsonPath("$.pregnancyId").value(pregnancyId));
        }
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='child'", Integer.class)).isEqualTo(1);
        assertThat(fhir.read("Patient", "child-" + childId).path("identifier").path(0).path("value").asText())
            .isEqualTo("CHDR-REGISTRY");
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
