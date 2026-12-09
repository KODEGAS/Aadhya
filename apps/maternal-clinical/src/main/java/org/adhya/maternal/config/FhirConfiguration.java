package org.adhya.maternal.config;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.rest.client.api.IGenericClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FhirConfiguration {
    @Bean
    FhirContext fhirContext() {
        FhirContext context = FhirContext.forR4();
        context.getRestfulClientFactory().setConnectTimeout(5_000);
        context.getRestfulClientFactory().setSocketTimeout(10_000);
        return context;
    }

    @Bean
    IGenericClient fhirClient(FhirContext context, @Value("${maternal.fhir-base-url}") String baseUrl) {
        return context.newRestfulGenericClient(baseUrl);
    }
}
