package com.adhya.clinical;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

interface FhirStore {
    void transaction(ArrayNode resources);

    ObjectNode read(String type, String id);

    ObjectNode patientEverything(String id);

    java.util.List<ObjectNode> search(String type, String field, String value);
}
