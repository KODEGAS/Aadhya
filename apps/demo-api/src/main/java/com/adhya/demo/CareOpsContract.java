package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.ClinicalRecords.Record;
import java.util.List;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

final class CareOpsContract {
    private CareOpsContract() {}

    record Subject(String kind, String id, String patient) {
        Subject(Record record) { this(record.kind(),record.id(),record.mother()); }
        Record reference() { return new Record(kind,id,patient,null,instance.objectNode(),0); }
    }
    record AlertAck(String id, Actor actor, String requestId) {}
    record ReminderAck(String key, Subject subject, Actor actor, String requestId) {}
    record ReminderDelivery(List<CareCalendar.Reminder> reminders, Actor actor) {}
    record CollectionUpdate(Subject subject, boolean collected, Actor actor, String requestId) {}
    record PatientScope(Actor actor, String patient) {}
    record RecordScope(Subject subject, Actor actor, String action, String requestId) {}

    static ApiProblem failure(RestClientException error) {
        if (error instanceof RestClientResponseException response) {
            return switch (response.getStatusCode().value()) {
                case 400 -> ApiProblem.bad("The care operations request was invalid.");
                case 403 -> ApiProblem.forbidden();
                case 404 -> ApiProblem.absent();
                case 409 -> ApiProblem.conflict("The operational record changed.");
                default -> ApiProblem.unavailable("The care operations service is unavailable.");
            };
        }
        return ApiProblem.unavailable("The care operations service is unavailable.");
    }
}
