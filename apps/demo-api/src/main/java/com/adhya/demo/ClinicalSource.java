package com.adhya.demo;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.ClinicalRecords.Record;

interface ClinicalSource {
    Record find(String kind, String id);
    Record require(String kind, String id);
    boolean canRead(Actor actor, String patient);
    void access(Actor actor, Record record, String action, String requestId);
}
