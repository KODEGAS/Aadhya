package com.adhya.iam.demo;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@Profile("workspace")
class DemoIamSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain workspaceApiSecurity(HttpSecurity http, @Value("${ADHYA_GATEWAY_KEY}") String secret) throws Exception {
        // The trusted same-origin gateway validates the Origin on writes. Every
        // request to these loopback routes must present its server-side gateway key.
        return http.securityMatcher("/api/v1/auth/**", "/api/v1/admin/users/**",
                "/api/v1/admin/iam-audit", "/internal/workspace/session")
            .csrf(csrf -> csrf.disable())
            .requestCache(cache -> cache.disable())
            .addFilterBefore(new GatewayFilter(secret), AuthorizationFilter.class)
            .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
            .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain workspaceFallback(HttpSecurity http) throws Exception {
        return http.requestCache(cache -> cache.disable())
            .authorizeHttpRequests(requests -> requests
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .anyRequest().denyAll())
            .build();
    }

    private static final class GatewayFilter extends OncePerRequestFilter {
        private final byte[] key;

        GatewayFilter(String secret) { this.key = secret.getBytes(StandardCharsets.UTF_8); }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String supplied = request.getHeader("X-Adhya-Gateway");
            if (supplied == null || !MessageDigest.isEqual(key, supplied.getBytes(StandardCharsets.UTF_8))) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            chain.doFilter(request, response);
        }
    }
}
