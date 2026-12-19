package com.adhya.clinical;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Profile("!test")
class HttpDependencyProbe implements DependencyProbe {
    private final RestClient iam;
    private final RestClient operations;
    private final RestClient fhir;

    HttpDependencyProbe(@Value("${adhya.iam-url}") String iamUrl,
                        @Value("${adhya.care-ops-url}") String careOpsUrl,
                        @Value("${adhya.fhir-url}") String fhirUrl) {
        this.iam = client(iamUrl);
        this.operations = client(careOpsUrl);
        this.fhir = client(fhirUrl);
    }

    @Override
    public boolean up(String service) {
        try {
            if ("fhir".equals(service)) {
                JsonNode body = fhir.get().uri("/metadata").retrieve().body(JsonNode.class);
                return body != null && "CapabilityStatement".equals(body.path("resourceType").asText());
            }
            RestClient target = "iam".equals(service) ? iam : operations;
            target.get().uri("/healthz").retrieve().toBodilessEntity();
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static RestClient client(String url) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        return RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }
}
