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
        db.update("DELETE FROM clinical_record");
        db.update("DELETE FROM clinical_outbox");
        db.update("DELETE FROM clinical_command");
        db.update("DELETE FROM clinical_opd");
        db.update("DELETE FROM clinical_index");
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-1", "Dr Synthetic", "DOCTOR", "Clinic A", ""));
    }

    @Test
    void repeatedMotherCreateKeepsOneFhirPatientAndProvenance() throws Exception {
        String body = motherBody("Synthetic Mother", "1990-01-01", "OPD-1");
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
        assertThat(fhir.size()).isEqualTo(4);

        ObjectNode patient = fhir.read("Patient", "mother-" + id);
        assertThat(patient.path("meta").path("source").asText()).isEqualTo("urn:adhya:maternal-clinical:mother-key-1");
        ObjectNode provenance = fhir.read("Provenance", "provenance-mother-" + id);
        assertThat(provenance.path("target").path(0).path("reference").asText()).isEqualTo("Patient/mother-" + id);
        assertThat(provenance.path("agent").path(0).path("who").path("reference").asText()).isEqualTo("Practitioner/doc-1");
        assertThat(provenance.path("entity").path(0).path("what").path("reference").asText())
            .isEqualTo("urn:adhya:maternal-clinical:mother-key-1");
    }

    @Test
    void motherRegistrationMapsDistrictClinicAndBloodGroupToFHIR() throws Exception {
        ObjectNode body = json.createObjectNode()
            .put("name", "Synthetic Mother")
            .put("dob", "1990-01-01")
            .put("opd", "OPD-MAP")
            .put("bloodGroup", "AB+")
            .put("district", "Galle")
            .put("clinic", "Clinic B");

        MvcResult created = postMother(body.toString(), "mother-map-key");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();

        ObjectNode patient = fhir.read("Patient", "mother-" + id);
        assertThat(patient.path("address").path(0).path("district").asText()).isEqualTo("Galle");
        assertThat(patient.path("managingOrganization").path("identifier").path("system").asText())
            .isEqualTo(FhirAdapter.SYSTEM + "clinic");
        assertThat(patient.path("managingOrganization").path("identifier").path("value").asText())
            .isEqualTo("Clinic A");
        ObjectNode patientPayload = null;
        for (var extension : patient.path("extension")) {
            if (FhirAdapter.RECORD.equals(extension.path("url").asText())) {
                patientPayload = (ObjectNode) json.readTree(extension.path("valueString").asText());
            }
        }
        assertThat(patientPayload).isNotNull();
        assertThat(patientPayload.has("clinic")).isFalse();
        assertThat(patientPayload.has("district")).isFalse();
        assertThat(patientPayload.has("bloodGroup")).isFalse();
        assertThat(json.readTree(created.getResponse().getContentAsString()).path("data").path("clinic").asText())
            .isEqualTo("Clinic A");

        ObjectNode observation = fhir.read("Observation", "blood-group-" + id);
        assertThat(observation.path("status").asText()).isEqualTo("final");
        assertThat(observation.path("subject").path("reference").asText()).isEqualTo("Patient/mother-" + id);
        assertThat(observation.path("code").path("coding").path(0).path("system").asText())
            .isEqualTo("http://loinc.org");
        assertThat(observation.path("code").path("coding").path(0).path("code").asText()).isEqualTo("882-1");
        assertThat(observation.path("valueCodeableConcept").path("text").asText()).isEqualTo("AB+");
        assertThat(fhir.read("Provenance", "provenance-blood-group-" + id)).isNotNull();

        mvc.perform(get("/api/v1/patients/mothers/" + id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.bloodGroup").value("AB+"))
            .andExpect(jsonPath("$.data.district").value("Galle"))
            .andExpect(jsonPath("$.data.clinic").value("Clinic A"));
    }

    @Test
    void invalidBloodGroupDoesNotWriteFHIROrDatabaseRecords() throws Exception {
        ObjectNode body = json.createObjectNode()
            .put("name", "Synthetic Mother")
            .put("dob", "1990-01-01")
            .put("opd", "OPD-BAD-BG")
            .put("bloodGroup", "ABO+")
            .put("district", "Galle");

        mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", "mother-invalid-blood-group")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString()))
            .andExpect(status().isBadRequest());

        assertThat(fhir.size()).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_record", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_command", Integer.class)).isZero();
    }

    @Test
    void invalidDistrictDoesNotWriteFHIROrDatabaseRecords() throws Exception {
        ObjectNode body = json.createObjectNode()
            .put("name", "Synthetic Mother")
            .put("dob", "1990-01-01")
            .put("opd", "OPD-BAD-DISTRICT")
            .put("bloodGroup", "O+")
            .put("district", "D".repeat(61));

        mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", "mother-invalid-district")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString()))
            .andExpect(status().isBadRequest());

        assertThat(fhir.size()).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_record", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index", Integer.class)).isZero();
    }

    @Test
    void unverifiedMidwifeIdIsRejectedWithoutWrites() throws Exception {
        ObjectNode body = json.createObjectNode()
            .put("name", "Synthetic Mother")
            .put("dob", "1990-01-01")
            .put("opd", "OPD-MIDWIFE")
            .put("bloodGroup", "O+")
            .put("district", "Galle")
            .put("midwife", "iam-user-1");

        mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", "mother-unverified-midwife")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString()))
            .andExpect(status().isServiceUnavailable());

        assertThat(fhir.size()).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_command", Integer.class)).isZero();
    }

    @Test
    void actorWithoutClinicCannotRegisterMother() throws Exception {
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "admin-1", "Admin", "ADMIN", null, ""));

        mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", "mother-no-clinic")
                .contentType(MediaType.APPLICATION_JSON)
                .content(motherBody("Synthetic Mother", "1990-01-01", "OPD-NO-CLINIC")))
            .andExpect(status().isForbidden());

        assertThat(fhir.size()).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index", Integer.class)).isZero();
    }

    @Test
    void differentBodyForTheSameKeyConflicts() throws Exception {
        postMother(motherBody("Synthetic Mother", "1990-01-01", "OPD-2"), "mother-key-2");
        mvc.perform(post("/api/v1/patients/mothers")
                .header("Idempotency-Key", "mother-key-2")
                .contentType(MediaType.APPLICATION_JSON)
                .content(motherBody("Other Mother", "1990-01-01", "OPD-2")))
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
                .content(motherBody("Synthetic Mother", "1990-01-01", "OPD-3")))
            .andExpect(status().isForbidden());
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index", Integer.class)).isZero();
    }

    @Test
    void anotherClinicCannotReadTheMother() throws Exception {
        MvcResult created = postMother(motherBody("Synthetic Mother", "1990-01-01", "OPD-4"), "mother-key-4");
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
        MvcResult createdMother = postMother(motherBody("Synthetic Mother", "1990-01-01", "OPD-P"), "mother-postpartum");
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

    private String motherBody(String name, String dob, String opd) {
        return json.createObjectNode()
            .put("name", name)
            .put("dob", dob)
            .put("opd", opd)
            .put("bloodGroup", "O+")
            .put("district", "Colombo")
            .toString();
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
