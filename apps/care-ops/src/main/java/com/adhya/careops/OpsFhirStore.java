package com.adhya.careops;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

interface OpsFhirStore {
    void transaction(ArrayNode resources);

    ObjectNode read(String type, String id);
}
