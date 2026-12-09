package org.adhya.maternal.api;

import ca.uhn.fhir.context.FhirContext;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.springframework.stereotype.Component;

@Component
public class FhirJson {
    private final FhirContext context;

    public FhirJson(FhirContext context) {
        this.context = context;
    }

    public String encode(IBaseResource resource) {
        return context.newJsonParser().setPrettyPrint(false).encodeResourceToString(resource);
    }
}
