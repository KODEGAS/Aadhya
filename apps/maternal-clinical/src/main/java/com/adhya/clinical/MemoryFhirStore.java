package com.adhya.clinical;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test")
class MemoryFhirStore implements FhirStore {
    private final ConcurrentHashMap<String, ObjectNode> resources = new ConcurrentHashMap<>();

    @Override
    public void transaction(ArrayNode batch) {
        batch.forEach(resource -> resources.put(key(resource.path("resourceType").asText(), resource.path("id").asText()),
            resource.deepCopy()));
    }

    @Override
    public ObjectNode read(String type, String id) {
        ObjectNode found = resources.get(key(type, id));
        return found == null ? null : found.deepCopy();
    }

    @Override
    public List<ObjectNode> search(String type, String field, String value) {
        var found = new ArrayList<ObjectNode>();
        resources.values().forEach(resource -> {
            if (type.equals(resource.path("resourceType").asText()) && value.equals(resource.path(field).asText()))
                found.add(resource.deepCopy());
        });
        return found;
    }

    @Override
    public ObjectNode patientEverything(String id) {
        ObjectNode patient = read("Patient", id);
        if (patient == null) return null;
        var bundle = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode()
            .put("resourceType", "Bundle").put("type", "searchset");
        bundle.putArray("entry").addObject().set("resource", patient);
        return bundle;
    }

    void clear() { resources.clear(); }

    int size() { return resources.size(); }

    List<ObjectNode> saved() {
        var copy = new ArrayList<ObjectNode>();
        resources.values().forEach(resource -> copy.add(resource.deepCopy()));
        return copy;
    }

    private static String key(String type, String id) { return type + "/" + id; }
}
