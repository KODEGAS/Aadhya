package org.adhya.maternal.security;

import java.io.IOException;
import java.util.List;
import org.adhya.maternal.api.FhirJson;
import org.adhya.maternal.api.OperationOutcomes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class SecurityConfiguration {
    private static final List<String> CLINICAL_ROLES = List.of("CLINIC_STAFF", "MIDWIFE", "DOCTOR", "ADMIN");

    @Bean
    JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${maternal.jwt-audience}") String audience) {
        NimbusJwtDecoder decoder = (NimbusJwtDecoder) JwtDecoders.fromIssuerLocation(issuer);
        OAuth2TokenValidator<Jwt> issuerValidator = JwtValidators.createDefaultWithIssuer(issuer);
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> jwt.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Required audience is missing", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuerValidator, audienceValidator));
        return decoder;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            @Value("${maternal.jwt-roles-claim}") String rolesClaim,
            FhirJson fhirJson) throws Exception {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(rolesClaim);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter authenticationConverter = new JwtAuthenticationConverter();
        authenticationConverter.setJwtGrantedAuthoritiesConverter(authorities);

        http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/mothers").hasAnyRole(CLINICAL_ROLES.toArray(String[]::new))
                        .requestMatchers(HttpMethod.GET, "/api/v1/mothers/**").hasAnyRole(CLINICAL_ROLES.toArray(String[]::new))
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(authenticationConverter))
                        .authenticationEntryPoint(fhirAuthenticationEntryPoint(fhirJson))
                        .accessDeniedHandler(fhirAccessDeniedHandler(fhirJson)));
        return http.build();
    }

    private AuthenticationEntryPoint fhirAuthenticationEntryPoint(FhirJson fhirJson) {
        return (request, response, exception) -> writeError(response, fhirJson, HttpServletResponse.SC_UNAUTHORIZED,
                OperationOutcomes.unauthorized());
    }

    private AccessDeniedHandler fhirAccessDeniedHandler(FhirJson fhirJson) {
        return (request, response, exception) -> writeError(response, fhirJson, HttpServletResponse.SC_FORBIDDEN,
                OperationOutcomes.forbidden());
    }

    private void writeError(HttpServletResponse response, FhirJson fhirJson, int status,
            org.hl7.fhir.r4.model.OperationOutcome outcome) throws IOException {
        response.setStatus(status);
        response.setContentType("application/fhir+json");
        response.getWriter().write(fhirJson.encode(outcome));
    }
}
