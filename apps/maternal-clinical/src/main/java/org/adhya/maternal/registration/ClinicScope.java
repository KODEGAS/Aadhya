package org.adhya.maternal.registration;

import java.util.Collection;
import java.util.List;
import org.adhya.maternal.api.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class ClinicScope {
    private final String clinicsClaim;

    public ClinicScope(@Value("${maternal.jwt-clinics-claim}") String clinicsClaim) {
        this.clinicsClaim = clinicsClaim;
    }

    public String requireSubject(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw forbidden();
        }
        return subject;
    }

    public void requireClinic(Jwt jwt, String clinicId) {
        Object value = jwt.getClaims().get(clinicsClaim);
        if (!(value instanceof Collection<?> clinics)
                || clinics.stream().anyMatch(clinic -> !(clinic instanceof String))) {
            throw forbidden();
        }
        List<String> clinicIds = clinics.stream().map(String.class::cast).toList();
        if (!clinicIds.contains(clinicId)) {
            throw forbidden();
        }
    }

    private ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "forbidden", "The caller is not authorized for this clinic.");
    }
}
