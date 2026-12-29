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
        assertThat(provenance.path("agent").path(0).path("who").path("identifier").path("system").asText())
            .isEqualTo(FhirAdapter.IAM_USER);
        assertThat(provenance.path("agent").path(0).path("who").path("identifier").path("value").asText())
            .isEqualTo("doc-1");
        assertThat(provenance.path("entity").path(0).path("what").path("reference").asText())
            .isEqualTo("urn:adhya:maternal-clinical:mother-key-1");
    }

    @Test
    void createsFhirObservationAndAmbulatoryEncounterAndReturnsLegacyAliases() throws Exception {
        String pregnancyId = createPregnancy("observation-map");
        String request = "{\"loinc\":\"8480-6\",\"type\":\"Systolic blood pressure\","
            + "\"value\":\"120\",\"unit\":\"mm[Hg]\",\"date\":\"2026-12-01\",\"abnormal\":true}";

        MvcResult created = postObservation(pregnancyId, request, "observation-map-key");
        ObjectNode response = (ObjectNode) json.readTree(created.getResponse().getContentAsString()).path("data");
        String observationId = "observation-" + response.path("id").asText();
        String encounterId = response.path("encounterId").asText();
        String responsePregnancyId = response.path("pregnancyId").asText();
        ObjectNode observation = fhir.read("Observation", observationId);
        ObjectNode encounter = fhir.read("Encounter", encounterId);
        ObjectNode episode = fhir.read("EpisodeOfCare", "pregnancy-" + responsePregnancyId);

        assertThat(response.path("code").asText()).isEqualTo("8480-6");
        assertThat(response.path("loinc").asText()).isEqualTo("8480-6");
        assertThat(response.path("type").asText()).isEqualTo("Systolic blood pressure");
        assertThat(observation.path("valueQuantity").path("value").decimalValue())
            .isEqualByComparingTo("120");
        assertThat(observation.path("valueQuantity").path("unit").asText()).isEqualTo("mm[Hg]");
        assertThat(observation.path("valueQuantity").path("system").asText())
            .isEqualTo("http://unitsofmeasure.org");
        assertThat(observation.path("valueQuantity").path("code").asText()).isEqualTo("mm[Hg]");
        assertThat(observation.has("valueString")).isFalse();
        assertThat(observation.path("code").path("coding").path(0).path("system").asText())
            .isEqualTo("http://loinc.org");
        assertThat(observation.path("code").path("coding").path(0).path("code").asText()).isEqualTo("8480-6");
        assertThat(observation.path("encounter").path("reference").asText()).isEqualTo("Encounter/" + encounterId);
        assertThat(observation.path("subject").path("reference").asText())
            .isEqualTo(episode.path("patient").path("reference").asText());
        assertThat(observation.path("performer").path(0).path("identifier").path("system").asText())
            .isEqualTo(FhirAdapter.IAM_USER);
        assertThat(observation.path("performer").path(0).path("identifier").path("value").asText())
            .isEqualTo("doc-1");
        assertThat(observation.path("performer").path(0).has("reference")).isFalse();
        assertThat(observation.path("interpretation").path(0).path("coding").path(0).path("code").asText())
            .isEqualTo("A");
        assertThat(encounter.path("status").asText()).isEqualTo("finished");
        assertThat(encounter.path("class").path("code").asText()).isEqualTo("AMB");
        assertThat(encounter.path("episodeOfCare").path(0).path("reference").asText())
            .isEqualTo("EpisodeOfCare/pregnancy-" + pregnancyId);

        String event = db.queryForObject("SELECT payload FROM clinical_outbox WHERE event_type='clinical.observation.recorded.v1'",
            String.class);
        ObjectNode eventData = (ObjectNode) json.readTree(event);
        assertThat(eventData.toString()).doesNotContain("8480-6");
        assertThat(eventData.has("value")).isFalse();
        assertThat(eventData.path("payload").has("value")).isFalse();
        assertThat(eventData.path("payload").has("code")).isFalse();
    }

    @Test
    void acceptsNewObservationFieldsAndPaginatesFilteredFhirReads() throws Exception {
        String pregnancyId = createPregnancy("observation-page");
        postObservation(pregnancyId, "{\"code\":\"8480-6\",\"display\":\"Systolic pressure\","
            + "\"value\":120,\"unit\":\"mm[Hg]\",\"date\":\"2026-12-01\"}", "observation-page-a");
        postObservation(pregnancyId, "{\"code\":\"8462-4\",\"display\":\"Diastolic pressure\","
            + "\"value\":80,\"unit\":\"mm[Hg]\",\"date\":\"2026-12-02\"}", "observation-page-b");

        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/observations")
                .param("page", "0").param("size", "1").param("code", "8480-6"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].data.code").value("8480-6"))
            .andExpect(jsonPath("$[0].data.type").value("Systolic pressure"));
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/observations")
                .param("page", "0").param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/observations")
                .param("page", "1").param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/observations")
                .param("page", "0").param("size", "51"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBadLoincUnitAndFutureObservationDateBeforeFhirWrite() throws Exception {
        String pregnancyId = createPregnancy("observation-validation");
        int before = fhir.size();
        String[] bodies = {
            "{\"code\":\"not-loinc\",\"value\":1,\"unit\":\"kg\",\"date\":\"2026-12-01\"}",
            "{\"code\":\"8480-6\",\"value\":1,\"unit\":\"bogus\",\"date\":\"2026-12-01\"}",
            "{\"code\":\"8480-6\",\"value\":\"not-a-number\",\"unit\":\"kg\",\"date\":\"2026-12-01\"}",
            "{\"code\":\"8480-6\",\"value\":1,\"unit\":\"kg\",\"date\":\"2099-01-01\"}"
        };
        String[] keys = {"observation-bad-code", "observation-bad-unit",
            "observation-bad-value", "observation-future-date"};
        for (int i = 0; i < bodies.length; i++) {
            mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/observations")
                    .header("Idempotency-Key", keys[i])
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(bodies[i]))
                .andExpect(status().isBadRequest());
        }
        assertThat(fhir.size()).isEqualTo(before);
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='observation'", Integer.class))
            .isZero();
    }

    @Test
    void wrongClinicCannotCreateObservation() throws Exception {
        String pregnancyId = createPregnancy("observation-wrong-clinic");
        int before = fhir.size();
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-2", "Dr Other", "DOCTOR", "Clinic B", ""));

        mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/observations")
                .header("Idempotency-Key", "observation-wrong-clinic-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"8480-6\",\"value\":120,\"unit\":\"mm[Hg]\",\"date\":\"2026-12-01\"}"))
            .andExpect(status().isForbidden());
        assertThat(fhir.size()).isEqualTo(before);
    }

    @Test
    void motherCanReadOwnObservationsAndDuplicateKeyDoesNotWriteAgain() throws Exception {
        String pregnancyId = createPregnancy("observation-mother-read");
        String body = "{\"code\":\"8480-6\",\"value\":120,\"unit\":\"mm[Hg]\",\"date\":\"2026-12-01\"}";
        MvcResult first = postObservation(pregnancyId, body, "observation-duplicate-key");
        int afterFirst = fhir.size();
        MvcResult repeated = postObservation(pregnancyId, body, "observation-duplicate-key");
        assertThat(json.readTree(repeated.getResponse().getContentAsString()).path("id").asText())
            .isEqualTo(json.readTree(first.getResponse().getContentAsString()).path("id").asText());
        assertThat(fhir.size()).isEqualTo(afterFirst);
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='observation'", Integer.class))
            .isEqualTo(1);

        String motherId = db.queryForObject(
            "SELECT mother_id FROM clinical_index WHERE kind='pregnancy' AND id=?", String.class, pregnancyId);
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "mother-user", "Synthetic Mother", "PATIENT", "Clinic A", motherId));
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/observations"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].data.code").value("8480-6"));
    }

    @Test
    void createsUltrasoundReportMeasurementsEncounterAndPagedMotherRead() throws Exception {
        String pregnancyId = createPregnancy("ultrasound-map");
        String body = "{\"type\":\"anatomy\",\"date\":\"2026-12-01\",\"fhr\":140,"
            + "\"efw\":3200,\"presentation\":\"cephalic\",\"placenta\":\"anterior\","
            + "\"afi\":12.5,\"findings\":\"Normal anatomy review.\"}";

        MvcResult created = mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/ultrasounds")
                .header("Idempotency-Key", "ultrasound-map-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andReturn();

        ObjectNode response = (ObjectNode) json.readTree(created.getResponse().getContentAsString()).path("data");
        String ultrasoundId = "ultrasound-" + response.path("id").asText();
        String encounterId = response.path("encounterId").asText();
        ObjectNode report = fhir.read("DiagnosticReport", ultrasoundId);
        ObjectNode encounter = fhir.read("Encounter", encounterId);

        assertThat(report.path("status").asText()).isEqualTo("final");
        assertThat(report.path("category").path(0).path("coding").path(0).path("code").asText()).isEqualTo("US");
        assertThat(report.path("code").path("text").asText()).isEqualTo("Obstetric ultrasound");
        assertThat(report.path("conclusion").asText()).isEqualTo("Normal anatomy review.");
        assertThat(report.path("encounter").path("reference").asText()).isEqualTo("Encounter/" + encounterId);
        assertThat(report.path("result").size()).isEqualTo(5);
        assertThat(report.path("extension").isArray()).isTrue();
        assertThat(encounter.path("status").asText()).isEqualTo("finished");
        assertThat(encounter.path("class").path("code").asText()).isEqualTo("AMB");
        assertThat(encounter.path("episodeOfCare").path(0).path("reference").asText())
            .isEqualTo("EpisodeOfCare/pregnancy-" + pregnancyId);

        ObjectNode fhr = fhir.read("Observation", "ultrasound-" + response.path("id").asText() + "-fhr");
        assertThat(fhr.path("valueQuantity").path("value").decimalValue()).isEqualByComparingTo("140");
        assertThat(fhr.path("valueQuantity").path("unit").asText()).isEqualTo("/min");
        assertThat(fhr.path("encounter").path("reference").asText()).isEqualTo("Encounter/" + encounterId);
        assertThat(fhr.path("performer").path(0).path("identifier").path("value").asText()).isEqualTo("doc-1");

        ObjectNode presentation = fhir.read("Observation",
            "ultrasound-" + response.path("id").asText() + "-presentation");
        assertThat(presentation.path("valueString").asText()).isEqualTo("cephalic");
        assertThat(presentation.path("extension").isArray()).isTrue();

        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/ultrasounds")
                .param("page", "0").param("size", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].data.findings").value("Normal anatomy review."));
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/ultrasounds")
                .param("page", "0").param("size", "51"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsUltrasoundFhrPresentationAndFutureDateBeforeFhirWrite() throws Exception {
        String pregnancyId = createPregnancy("ultrasound-validation");
        int before = fhir.size();
        String[] bodies = {
            "{\"type\":\"growth\",\"date\":\"2026-12-01\",\"fhr\":300}",
            "{\"type\":\"anatomy\",\"date\":\"2026-12-01\",\"presentation\":\"sideways\"}",
            "{\"type\":\"dating\",\"date\":\"2099-01-01\",\"findings\":\"Synthetic finding\"}"
        };
        String[] keys = {"ultrasound-bad-fhr", "ultrasound-bad-presentation", "ultrasound-future"};
        for (int i = 0; i < bodies.length; i++) {
            mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/ultrasounds")
                    .header("Idempotency-Key", keys[i])
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(bodies[i]))
                .andExpect(status().isBadRequest());
        }
        assertThat(fhir.size()).isEqualTo(before);
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='ultrasound'", Integer.class))
            .isZero();
    }

    @Test
    void wrongClinicCannotCreateUltrasoundAndMotherCanReadOwn() throws Exception {
        String pregnancyId = createPregnancy("ultrasound-auth");
        int before = fhir.size();
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-2", "Dr Other", "DOCTOR", "Clinic B", ""));
        mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/ultrasounds")
                .header("Idempotency-Key", "ultrasound-wrong-clinic")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"growth\",\"date\":\"2026-12-01\",\"efw\":3000}"))
            .andExpect(status().isForbidden());
        assertThat(fhir.size()).isEqualTo(before);

        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "doc-1", "Dr Synthetic", "DOCTOR", "Clinic A", ""));
        postUltrasound(pregnancyId,
            "{\"type\":\"growth\",\"date\":\"2026-12-01\",\"efw\":3000}",
            "ultrasound-auth-create");
        String motherId = db.queryForObject(
            "SELECT mother_id FROM clinical_index WHERE kind='pregnancy' AND id=?", String.class, pregnancyId);
        when(actors.identity(any())).thenReturn(new ClinicalActorContext.Actor(
            "mother-user", "Synthetic Mother", "PATIENT", "Clinic A", motherId));
        mvc.perform(get("/api/v1/pregnancies/" + pregnancyId + "/ultrasounds"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void duplicateUltrasoundKeyReplaysWithoutAdditionalFhirResources() throws Exception {
        String pregnancyId = createPregnancy("ultrasound-duplicate");
        String body = "{\"type\":\"dating\",\"date\":\"2026-12-01\",\"findings\":\"Synthetic finding\"}";
        MvcResult first = postUltrasound(pregnancyId, body, "ultrasound-duplicate-key");
        int afterFirst = fhir.size();
        MvcResult repeated = postUltrasound(pregnancyId, body, "ultrasound-duplicate-key");

        assertThat(json.readTree(repeated.getResponse().getContentAsString()).path("id").asText())
            .isEqualTo(json.readTree(first.getResponse().getContentAsString()).path("id").asText());
        assertThat(fhir.size()).isEqualTo(afterFirst);
        assertThat(db.queryForObject("SELECT count(*) FROM clinical_index WHERE kind='ultrasound'", Integer.class))
            .isEqualTo(1);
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

    private String createPregnancy(String prefix) throws Exception {
        String motherId = json.readTree(postMother(
            "{\"name\":\"Synthetic Mother\",\"dob\":\"1990-01-01\",\"opd\":\"OPD-" + prefix + "\"}",
            prefix + "-mother").getResponse().getContentAsString()).path("id").asText();
        MvcResult created = mvc.perform(post("/api/v1/patients/mothers/" + motherId + "/pregnancies")
                .header("Idempotency-Key", prefix + "-pregnancy")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lmp\":\"2026-01-01\",\"gravida\":1,\"para\":0}"))
            .andExpect(status().isCreated())
            .andReturn();
        return json.readTree(created.getResponse().getContentAsString()).path("id").asText();
    }

    private MvcResult postObservation(String pregnancyId, String body, String key) throws Exception {
        return mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/observations")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andReturn();
    }

    private MvcResult postUltrasound(String pregnancyId, String body, String key) throws Exception {
        return mvc.perform(post("/api/v1/pregnancies/" + pregnancyId + "/ultrasounds")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andReturn();
    }
}
