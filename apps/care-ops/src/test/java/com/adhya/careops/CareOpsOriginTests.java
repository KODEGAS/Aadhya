package com.adhya.careops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.UUID;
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
class CareOpsOriginTests {
    @Autowired MockMvc mvc;
    @Autowired MemoryOpsFhirStore fhir;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @MockitoBean CareOpsActorContext actors;
    @MockitoBean ClinicalWorkspaceClient childReminders;

    @BeforeEach
    void clinic() {
        fhir.clear();
        db.update("DELETE FROM processed_event");
        db.update("DELETE FROM operational_chdr_task");
        db.update("DELETE FROM reminder_delivery");
        db.update("DELETE FROM ops_command");
        db.update("DELETE FROM reminder_ack");
        db.update("DELETE FROM appointment_workflow");
        db.update("DELETE FROM medication_collection");
        db.update("DELETE FROM operations_audit");
        db.update("DELETE FROM operational_alert");
        db.update("DELETE FROM operational_patient");
        var patient = json.createObjectNode().put("resourceType", "Patient").put("id", "patient-1");
        patient.putObject("meta").putArray("tag").addObject()
            .put("system", CareOpsFhirAdapter.SYSTEM + "clinic").put("code", "Clinic A");
        fhir.put(patient);
        var prescription = json.createObjectNode().put("resourceType", "MedicationRequest").put("id", "request-1");
        prescription.putObject("subject").put("reference", "Patient/patient-1");
        prescription.putObject("medicationCodeableConcept").put("text", "Synthetic item");
        fhir.put(prescription);
        when(childReminders.read(any())).thenReturn(json.createArrayNode().add(json.createObjectNode()
            .put("childId", "child-1").put("key", "vax-due-child-1-bcg")));
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "doc-1", "Dr Synthetic", "DOCTOR", "Clinic A", ""));
    }

    @Test
    void repeatedAppointmentCreateKeepsOneAppointmentAndProvenance() throws Exception {
        String body = appointmentBody("Synthetic visit");
        MvcResult created = postAppointment(body, "appt-key-1");
        postAppointment(body, "appt-key-1");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        String fhirId = "appointment-" + id;

        assertThat(count("Appointment")).isEqualTo(1);
        assertThat(count("Provenance")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT count(*) FROM appointment_workflow", Integer.class)).isEqualTo(1);

        ObjectNode appointment = fhir.read("Appointment", fhirId);
        assertThat(appointment.path("status").asText()).isEqualTo("booked");
        assertThat(appointment.path("meta").path("source").asText()).isEqualTo("urn:adhya:care-ops:appt-key-1");
        ObjectNode provenance = fhir.saved().stream()
            .filter(resource -> "Provenance".equals(resource.path("resourceType").asText()))
            .findFirst().orElseThrow();
        assertThat(provenance.path("target").path(0).path("reference").asText()).isEqualTo("Appointment/" + fhirId);
        assertThat(provenance.path("agent").path(0).path("who").path("identifier").path("value").asText()).isEqualTo("doc-1");
        assertThat(provenance.path("entity").path(0).path("what").path("reference").asText()).isEqualTo("urn:adhya:care-ops:appt-key-1");
    }

    @Test
    void differentAppointmentBodyForTheSameKeyConflicts() throws Exception {
        postAppointment(appointmentBody("Synthetic visit"), "appt-key-2");
        mvc.perform(post("/api/v1/appointments")
                .header("Idempotency-Key", "appt-key-2")
                .contentType(MediaType.APPLICATION_JSON)
                .content(appointmentBody("Different visit")))
            .andExpect(status().isConflict());
        assertThat(count("Appointment")).isEqualTo(1);
    }

    @Test
    void statusChangeUpdatesTheSameAppointment() throws Exception {
        MvcResult created = postAppointment(appointmentBody("Synthetic visit"), "appt-key-3");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        String fhirId = "appointment-" + id;

        mvc.perform(post("/api/v1/appointments/" + id + "/cancel").header("Idempotency-Key", "cancel-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post("/api/v1/appointments/" + id + "/cancel").header("Idempotency-Key", "cancel-2"))
            .andExpect(status().isOk());

        assertThat(count("Appointment")).isEqualTo(1);
        assertThat(count("Provenance")).isEqualTo(2);
        assertThat(fhir.read("Appointment", fhirId).path("status").asText()).isEqualTo("cancelled");
        assertThat(fhir.saved().stream().filter(resource -> "Provenance".equals(resource.path("resourceType").asText()))
            .anyMatch(resource -> "Appointment status CANCELLED".equals(resource.path("reason").path(0).path("text").asText()))).isTrue();
    }

    @Test
    void otherClinicCannotChangeTheAppointment() throws Exception {
        MvcResult created = postAppointment(appointmentBody("Synthetic visit"), "appt-key-4");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "doc-2", "Dr Other", "DOCTOR", "Clinic B", ""));
        mvc.perform(post("/api/v1/appointments/" + id + "/cancel").header("Idempotency-Key", "cancel-other"))
            .andExpect(status().isForbidden());
        assertThat(fhir.read("Appointment", "appointment-" + id).path("status").asText()).isEqualTo("booked");
    }

    @Test
    void collectionStoresTheSlotAndCollectWritesOneDispense() throws Exception {
        String body = """
            {"fhirPatientId":"patient-1","medicationRequestFhirId":"request-1","slotStart":"2026-12-20T10:00:00Z","slotEnd":"2026-12-20T10:30:00Z"}
            """;
        assertThat(count("MedicationDispense")).isZero();
        MvcResult booked = mvc.perform(post("/api/v1/medication-collections")
                .header("Idempotency-Key", "slot-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("BOOKED"))
            .andReturn();
        assertThat(count("MedicationDispense")).isZero();
        assertThat(count("Provenance")).isZero();
        String id = json.readTree(booked.getResponse().getContentAsString()).path("id").asText();

        mvc.perform(post("/api/v1/medication-collections/" + id + "/collect").header("Idempotency-Key", "collect-1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("COLLECTED"))
            .andExpect(jsonPath("$.medication_dispense_fhir_id").value("dispense-" + id));
        mvc.perform(post("/api/v1/medication-collections/" + id + "/collect").header("Idempotency-Key", "collect-2"))
            .andExpect(status().isOk());

        assertThat(count("MedicationDispense")).isEqualTo(1);
        assertThat(count("Provenance")).isEqualTo(1);
        ObjectNode dispense = fhir.read("MedicationDispense", "dispense-" + id);
        assertThat(dispense.path("medicationCodeableConcept").path("text").asText()).isEqualTo("Synthetic item");
        assertThat(dispense.has("dosageInstruction")).isFalse();
        assertThat(dispense.path("authorizingPrescription").path(0).path("reference").asText()).isEqualTo("MedicationRequest/request-1");
        assertThat(dispense.path("meta").path("source").asText()).isEqualTo("urn:adhya:care-ops:collect-1");
    }

    @Test
    void reminderAcknowledgementStaysOperational() throws Exception {
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "phm-1", "Synthetic Midwife", "MIDWIFE", "Clinic A", ""));
        mvc.perform(post("/api/v1/children/child-1/reminders/acknowledge")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"key\":\"vax-due-child-1-bcg\"}"))
            .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/children/child-1/reminders/acknowledge")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"key\":\"vax-due-child-1-bcg\"}"))
            .andExpect(status().isNoContent());
        assertThat(db.queryForObject("SELECT count(*) FROM reminder_ack", Integer.class)).isEqualTo(1);
        assertThat(count("Provenance")).isZero();
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "mother-1", "Synthetic Mother", "PATIENT", "Clinic A", "patient-1"));
        mvc.perform(post("/api/v1/children/child-1/reminders/acknowledge")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"key\":\"vax-due-child-1-bcg\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void notificationStreamIsServedByCareOperations() throws Exception {
        db.update("INSERT INTO operational_patient(patient_id,clinic,name) VALUES(?,?,?)", "patient-1", "Clinic A", "Synthetic Mother");
        db.update("INSERT INTO operational_alert(id,patient_id,severity,title,detail,source_event_id,occurred_at) VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP)",
            "alert-1", "patient-1", "WARNING", "Synthetic review", "Synthetic detail", UUID.randomUUID());
        MvcResult async = mvc.perform(get("/api/v1/notifications/stream"))
            .andExpect(request().asyncStarted())
            .andReturn();
        mvc.perform(asyncDispatch(async))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("Synthetic review")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:alerts")));
    }

    @Test
    void bookingCompletionCanRetryAfterTheClinicalHandoffFails() throws Exception {
        MvcResult created = postAppointment(appointmentBody("Synthetic visit"), "handoff-booking");
        String id = json.readTree(created.getResponse().getContentAsString()).path("id").asText();
        String fhirId = "appointment-" + id;
        org.mockito.Mockito.doThrow(new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Synthetic outage"))
            .doNothing().when(childReminders).recordVisit(org.mockito.ArgumentMatchers.eq(fhirId), any());
        String path = "/api/v1/appointments/" + id + "/complete";
        mvc.perform(post(path).header("Idempotency-Key", "handoff-complete"))
            .andExpect(status().isServiceUnavailable());
        assertThat(db.queryForObject("SELECT status FROM appointment_workflow WHERE id=?", String.class, id))
            .isEqualTo("BOOKED");
        mvc.perform(post(path).header("Idempotency-Key", "handoff-complete"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(post(path).header("Idempotency-Key", "handoff-complete"))
            .andExpect(status().isOk());
        org.mockito.Mockito.verify(childReminders, org.mockito.Mockito.times(2))
            .recordVisit(org.mockito.ArgumentMatchers.eq(fhirId), any());
        assertThat(count("Appointment")).isEqualTo(1);
        assertThat(db.queryForObject("SELECT count(*) FROM ops_command WHERE request_id=?", Integer.class, "handoff-complete"))
            .isEqualTo(1);
    }

    @Test
    void alertPaginationKeepsOtherFamiliesInTheSameClinicOutOfScope() throws Exception {
        for (String patientId : java.util.List.of("mother-family-1", "mother-family-2")) {
            db.update("INSERT INTO operational_patient(patient_id,clinic,name) VALUES(?,?,?)",
                patientId, "Clinic A", "Synthetic family");
        }
        for (int index = 1; index <= 3; index++) {
            db.update("INSERT INTO operational_alert(id,patient_id,severity,title,detail,source_event_id,occurred_at) VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP)",
                "test-alert-" + index, index == 3 ? "mother-family-2" : "mother-family-1", "INFO",
                "Synthetic alert", "Synthetic alert detail", UUID.randomUUID());
        }
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "mother-user", "Synthetic Mother", "PATIENT", "Clinic A", "family-1"));
        mvc.perform(get("/api/v1/alerts").param("limit", "1").param("offset", "0"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("test-alert-2"));
        mvc.perform(get("/api/v1/alerts").param("limit", "1").param("offset", "1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("test-alert-1"));
        mvc.perform(get("/api/v1/alerts").param("limit", "1").param("offset", "2"))
            .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/v1/alerts").param("limit", "501")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/alerts/test-alert-3/acknowledge")).andExpect(status().isForbidden());
    }

    @Test
    void bookingRejectsMissingIdentityAndNonClinicalRolesBeforeWriting() throws Exception {
        for (var actor : java.util.List.of(
                new CareOpsActorContext.Actor("", "Synthetic", "DOCTOR", "Clinic A", ""),
                new CareOpsActorContext.Actor("user-1", "Synthetic", "PATIENT", "Clinic A", "patient-1"),
                new CareOpsActorContext.Actor("admin-1", "Synthetic", "ADMIN", "Clinic A", ""))) {
            when(actors.identity(any())).thenReturn(actor);
            mvc.perform(post("/api/v1/appointments").header("Idempotency-Key", "denied-booking")
                    .contentType(MediaType.APPLICATION_JSON).content(appointmentBody("Synthetic visit")))
                .andExpect(actor.id().isEmpty() ? status().isUnauthorized() : status().isForbidden());
        }
        assertThat(count("Appointment")).isZero();
        assertThat(count("Provenance")).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM appointment_workflow", Integer.class)).isZero();
    }

    @Test
    void invalidWindowsDoNotReserveTheBookingKey() throws Exception {
        var body = (ObjectNode) json.readTree(appointmentBody("Synthetic visit"));
        for (String end : java.util.List.of("2026-12-20T09:00:00Z", "2026-12-20T10:00:00+05:30",
                "2026-12-20T09:30:00", "invalid")) {
            mvc.perform(post("/api/v1/appointments").header("Idempotency-Key", "invalid-window")
                    .contentType(MediaType.APPLICATION_JSON).content(body.put("endsAt", end).toString()))
                .andExpect(status().isBadRequest());
        }
        assertThat(count("Appointment")).isZero();
        postAppointment(appointmentBody("Synthetic visit"), "invalid-window");
        assertThat(count("Appointment")).isEqualTo(1);
    }

    private String bookingId(String key) throws Exception {
        var result = postAppointment(appointmentBody("Synthetic visit"), key);
        return json.readTree(result.getResponse().getContentAsString()).required("id").asText();
    }

    @Test
    void rescheduleNormalizesOffsetsAndDetectsChangedRetries() throws Exception {
        String id = bookingId("move-booking");
        String path = "/api/v1/appointments/" + id + "/reschedule";
        var change = json.createObjectNode().put("startsAt", "2026-12-21T10:30:00+05:30")
            .put("endsAt", "2026-12-21T11:00:00+05:30");
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(path).header("Idempotency-Key", "move-slot")
                    .contentType(MediaType.APPLICATION_JSON).content(change.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("BOOKED"));
        }
        change.put("endsAt", "2026-12-21T11:30:00+05:30");
        mvc.perform(post(path).header("Idempotency-Key", "move-slot")
                .contentType(MediaType.APPLICATION_JSON).content(change.toString()))
            .andExpect(status().isConflict());
        var stored = fhir.read("Appointment", "appointment-" + id);
        assertThat(stored.required("start").asText()).isEqualTo("2026-12-21T05:00:00Z");
        assertThat(stored.required("end").asText()).isEqualTo("2026-12-21T05:30:00Z");
        assertThat(count("Provenance")).isEqualTo(2);
        assertThat(db.queryForObject("SELECT count(*) FROM ops_command", Integer.class)).isOne();
    }

    @Test
    void cancelledAndMissedVisitsCannotTriggerAClinicalHandoff() throws Exception {
        for (String action : java.util.List.of("cancel", "no-show")) {
            String id = bookingId("booking-" + action);
            String path = "/api/v1/appointments/" + id + "/";
            mvc.perform(post(path + action).header("Idempotency-Key", "mark-" + action))
                .andExpect(status().isOk());
            mvc.perform(post(path + "complete").header("Idempotency-Key", "late-" + action))
                .andExpect(status().isConflict());
            assertThat(fhir.read("Appointment", "appointment-" + id).required("status").asText())
                .isEqualTo(action.equals("cancel") ? "cancelled" : "noshow");
        }
        org.mockito.Mockito.verify(childReminders, org.mockito.Mockito.never()).recordVisit(any(), any());
        assertThat(db.queryForObject("SELECT count(*) FROM ops_command", Integer.class)).isEqualTo(2);
    }

    @Test
    void bookingListsAreScopedAndDoNotExposeCommandHashes() throws Exception {
        String id = bookingId("scoped-booking");
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "user-1", "Synthetic", "PATIENT", "Clinic A", "patient-1"));
        mvc.perform(get("/api/v1/appointments")).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(id))
            .andExpect(jsonPath("$[0].command_hash").doesNotExist());
        for (var other : java.util.List.of(
                new CareOpsActorContext.Actor("user-2", "Synthetic", "PATIENT", "Clinic A", "patient-2"),
                new CareOpsActorContext.Actor("doc-2", "Synthetic", "DOCTOR", "Clinic B", ""))) {
            when(actors.identity(any())).thenReturn(other);
            mvc.perform(get("/api/v1/appointments")).andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        }
    }

    private ObjectNode slot() {
        return json.createObjectNode().put("fhirPatientId", "patient-1").put("medicationRequestFhirId", "request-1")
            .put("slotStart", "2026-12-22T10:00:00Z").put("slotEnd", "2026-12-22T10:30:00Z");
    }

    private org.springframework.test.web.servlet.ResultActions reserve(ObjectNode slot, String key) throws Exception {
        return mvc.perform(post("/api/v1/medication-collections").header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON).content(slot.toString()));
    }

    @Test
    void missingOrMismatchedPrescriptionsNeverCreateACollection() throws Exception {
        var other = fhir.read("MedicationRequest", "request-1").put("id", "other-request");
        other.putObject("subject").put("reference", "Patient/patient-2");
        fhir.put(other);
        for (String request : java.util.List.of("missing-request", "other-request")) {
            reserve(slot().put("medicationRequestFhirId", request), "denied-" + request)
                .andExpect(status().isUnprocessableEntity());
        }
        assertThat(db.queryForObject("SELECT count(*) FROM medication_collection", Integer.class)).isZero();
        assertThat(count("MedicationDispense")).isZero();
    }

    @Test
    void collectionRetriesCannotMoveTheSlotOrCreateAnotherReservation() throws Exception {
        var booked = reserve(slot(), "same-slot").andExpect(status().isCreated()).andReturn();
        String id = json.readTree(booked.getResponse().getContentAsString()).required("id").asText();
        reserve(slot(), "same-slot").andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.command_hash").doesNotExist());
        reserve(slot().put("slotEnd", "2026-12-22T11:30:00Z"), "same-slot").andExpect(status().isConflict());
        assertThat(db.queryForObject("SELECT count(*) FROM medication_collection", Integer.class)).isOne();
        assertThat(db.queryForObject("SELECT count(*) FROM operations_audit WHERE action='MEDICATION_COLLECTION_CREATE'",
            Integer.class)).isOne();
        assertThat(count("MedicationDispense")).isZero();
    }

    @Test
    void unauthorizedCollectionLeavesTheReservationIntact() throws Exception {
        var booked = reserve(slot(), "guard-slot").andExpect(status().isCreated()).andReturn();
        String id = json.readTree(booked.getResponse().getContentAsString()).required("id").asText();
        for (var actor : java.util.List.of(
                new CareOpsActorContext.Actor("user-1", "Synthetic", "PATIENT", "Clinic A", "patient-1"),
                new CareOpsActorContext.Actor("doc-2", "Synthetic", "DOCTOR", "Clinic B", ""))) {
            when(actors.identity(any())).thenReturn(actor);
            mvc.perform(post("/api/v1/medication-collections/" + id + "/collect")
                    .header("Idempotency-Key", "blocked-dispense"))
                .andExpect(status().isForbidden());
        }
        assertThat(db.queryForObject("SELECT status FROM medication_collection WHERE id=?", String.class, id))
            .isEqualTo("BOOKED");
        assertThat(count("MedicationDispense")).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM ops_command", Integer.class)).isZero();
    }

    @Test
    void dispenseRechecksTheCurrentPrescriptionSubject() throws Exception {
        var booked = reserve(slot(), "subject-change").andExpect(status().isCreated()).andReturn();
        String id = json.readTree(booked.getResponse().getContentAsString()).required("id").asText();
        var prescription = fhir.read("MedicationRequest", "request-1");
        prescription.putObject("subject").put("reference", "Patient/patient-2");
        fhir.put(prescription);
        mvc.perform(post("/api/v1/medication-collections/" + id + "/collect")
                .header("Idempotency-Key", "stale-subject"))
            .andExpect(status().isUnprocessableEntity());
        assertThat(count("MedicationDispense")).isZero();
        assertThat(db.queryForObject("SELECT status FROM medication_collection WHERE id=?", String.class, id))
            .isEqualTo("BOOKED");
        assertThat(db.queryForObject("SELECT count(*) FROM operations_audit WHERE action='MEDICATION_COLLECTION'",
            Integer.class)).isZero();
    }

    @Test
    void reminderKeysCannotBeReusedForAnotherChild() throws Exception {
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "phm-1", "Synthetic Midwife", "MIDWIFE", "Clinic A", ""));
        for (String child : java.util.List.of("child-1", "child-2")) {
            String key = "child-1".equals(child) ? "unknown" : "vax-due-child-1-bcg";
            mvc.perform(post("/api/v1/children/" + child + "/reminders/acknowledge")
                    .contentType(MediaType.APPLICATION_JSON).content(json.createObjectNode().put("key", key).toString()))
                .andExpect(status().isNotFound());
        }
        assertThat(db.queryForObject("SELECT count(*) FROM reminder_ack", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM operations_audit", Integer.class)).isZero();
    }

    @Test
    void refreshingRemindersTracksEachViewerOnceAndKeepsAcknowledgements() throws Exception {
        var first = new CareOpsActorContext.Actor("phm-1", "Synthetic", "MIDWIFE", "Clinic A", "");
        var second = new CareOpsActorContext.Actor("phm-2", "Synthetic", "MIDWIFE", "Clinic A", "");
        when(actors.identity(any())).thenReturn(first);
        String path = "/api/v1/notifications/reminders";
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.acks").isEmpty());
        mvc.perform(post("/api/v1/children/child-1/reminders/acknowledge")
                .contentType(MediaType.APPLICATION_JSON).content("{\"key\":\"vax-due-child-1-bcg\"}"))
            .andExpect(status().isNoContent());
        for (var viewer : java.util.List.of(first, second, second)) {
            when(actors.identity(any())).thenReturn(viewer);
            mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.acks['vax-due-child-1-bcg']").isNotEmpty());
        }
        assertThat(db.queryForObject("SELECT count(*) FROM reminder_delivery WHERE scope_id='child-1'",
            Integer.class)).isEqualTo(2);
    }

    @Test
    void followUpUsesTheAuthenticatedAuthorAndKeepsTheSourceReference() throws Exception {
        var child = fhir.read("Patient", "patient-1").put("id", "child-1");
        fhir.put(child);
        var task = json.createObjectNode().put("childFhirId", "child-1")
            .put("sourceFhirResourceId", "Observation/synthetic-1")
            .put("assignedToUserId", "phm-1").put("createdByUserId", "spoofed");
        mvc.perform(post("/api/v1/chdr/tasks").contentType(MediaType.APPLICATION_JSON).content(task.toString()))
            .andExpect(status().isCreated());
        var saved = db.queryForMap("SELECT * FROM operational_chdr_task");
        assertThat(saved.get("child_fhir_id")).isEqualTo("child-1");
        assertThat(saved.get("source_fhir_resource_id")).isEqualTo("Observation/synthetic-1");
        assertThat(saved.get("created_by_user_id")).isEqualTo("doc-1");
        assertThat(saved.get("assigned_to_user_id")).isEqualTo("phm-1");
        assertThat(saved.get("status")).isEqualTo("OPEN");
        assertThat(count("Observation")).isZero();
    }

    @Test
    void followUpRequiresAnExistingSubjectAndAuthorizedCareTeam() throws Exception {
        String path = "/api/v1/chdr/tasks";
        String task = "{\"childFhirId\":\"child-1\"}";
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(task))
            .andExpect(status().isUnprocessableEntity());
        fhir.put(fhir.read("Patient", "patient-1").put("id", "child-1"));
        for (var actor : java.util.List.of(
                new CareOpsActorContext.Actor("user-1", "Synthetic", "PATIENT", "Clinic A", "child-1"),
                new CareOpsActorContext.Actor("phm-1", "Synthetic", "MIDWIFE", "Clinic B", ""))) {
            when(actors.identity(any())).thenReturn(actor);
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(task))
                .andExpect(status().isForbidden());
        }
        assertThat(db.queryForObject("SELECT count(*) FROM operational_chdr_task", Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM operations_audit", Integer.class)).isZero();
    }

    @Test
    void auditLogRestrictsReadersAndOmitsTheAppointmentReason() throws Exception {
        postAppointment(appointmentBody("Synthetic private reason"), "audit-check");
        String path = "/api/v1/admin/audit-logs";
        mvc.perform(get(path)).andExpect(status().isForbidden());
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "admin-1", "Synthetic", "ADMIN", "Clinic A", ""));
        mvc.perform(get(path)).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].actor").value("doc-1"))
            .andExpect(jsonPath("$[0].action").value("APPOINTMENT_CREATE"))
            .andExpect(jsonPath("$[0].outcome").value("SUCCESS"))
            .andExpect(content().string(org.hamcrest.Matchers.not(
                org.hamcrest.Matchers.containsString("Synthetic private reason"))));
    }

    @org.springframework.beans.factory.annotation.Value("${adhya.internal-service-key}")
    String testServiceKey;

    @Test
    void eventRedeliveryCreatesOneAlertAndOnlyAfterServiceAuthorization() throws Exception {
        String event = """
            {"eventId":"00000000-0000-4000-8000-000000000072","eventType":"clinical.observation.recorded.v1",
             "fhirPatientId":"patient-1","occurredAt":"2026-12-01T00:00:00Z","payload":{"severity":"WARNING"}}
            """;
        String path = "/internal/v1/events";
        mvc.perform(post(path).header("X-Adhya-Service-Key", "invalid")
                .contentType(MediaType.APPLICATION_JSON).content(event))
            .andExpect(status().isForbidden());
        assertThat(db.queryForObject("SELECT count(*) FROM processed_event", Integer.class)).isZero();
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(path).header("X-Adhya-Service-Key", testServiceKey)
                    .contentType(MediaType.APPLICATION_JSON).content(event))
                .andExpect(status().isAccepted());
        }
        assertThat(db.queryForObject("SELECT count(*) FROM processed_event", Integer.class)).isOne();
        assertThat(db.queryForObject("SELECT count(*) FROM operational_alert WHERE patient_id='patient-1' AND severity='WARNING'",
            Integer.class)).isOne();
    }

    @Test
    void alertAcknowledgementsKeepTheFirstResponderAndAuditBothActions() throws Exception {
        db.update("INSERT INTO operational_patient(patient_id,clinic,name) VALUES(?,?,?)",
            "patient-1", "Clinic A", "Synthetic");
        db.update("INSERT INTO operational_alert(id,patient_id,severity,title,detail,source_event_id,occurred_at) VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP)",
            "review-1", "patient-1", "INFO", "Synthetic review", "Synthetic detail", UUID.randomUUID());
        String path = "/api/v1/alerts/review-1/acknowledge";
        mvc.perform(post(path)).andExpect(status().isNoContent());
        when(actors.identity(any())).thenReturn(new CareOpsActorContext.Actor(
            "phm-1", "Synthetic", "MIDWIFE", "Clinic A", ""));
        mvc.perform(post(path)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/alerts")).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].acknowledged").value(true))
            .andExpect(jsonPath("$[0].acknowledgedBy").value("doc-1"));
        assertThat(db.queryForList("SELECT actor_id FROM operations_audit WHERE resource='Alert/review-1'", String.class))
            .containsExactlyInAnyOrder("doc-1", "phm-1");
    }

    private MvcResult postAppointment(String body, String key) throws Exception {
        return mvc.perform(post("/api/v1/appointments")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andReturn();
    }

    private static String appointmentBody(String reason) {
        return "{\"fhirPatientId\":\"patient-1\",\"startsAt\":\"2026-12-20T09:00:00Z\",\"endsAt\":\"2026-12-20T09:30:00Z\",\"reason\":\"" + reason + "\"}";
    }

    private long count(String type) {
        return fhir.saved().stream().filter(resource -> type.equals(resource.path("resourceType").asText())).count();
    }
}
