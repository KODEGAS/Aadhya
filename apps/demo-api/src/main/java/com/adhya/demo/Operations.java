package com.adhya.demo;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.ClinicalRecords.Record;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;

interface Operations {
    void seedAlert(JsonNode item);
    List<Map<String,Object>> alerts(Actor actor);
    void acknowledgeAlert(String id, Actor actor, String requestId);
    void acknowledgeReminder(String key, Record subject, Actor actor, String requestId);
    void deliverReminders(List<CareCalendar.Reminder> reminders, Actor actor);
    Map<String,String> reminderAcks(List<String> ids);
    boolean collected(String prescription);
    void seedCollection(String prescription, String patient, boolean collected);
    void collect(Record prescription, boolean collected, Actor actor, String requestId);
    int processedEvents();
    List<Map<String,Object>> auditLog();
}
