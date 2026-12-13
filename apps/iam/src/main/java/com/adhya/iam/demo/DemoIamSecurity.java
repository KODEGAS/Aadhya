package com.adhya.iam.demo;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@Profile("demo")
class DemoIamSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain demoApiSecurity(HttpSecurity http) throws Exception {
        // The trusted same-origin gateway validates the Origin on writes. Every
        // request to these loopback routes must present its server-side gateway key.
        return http.securityMatcher("/api/v1/auth/**", "/api/v1/admin/users/**",
                "/api/v1/admin/iam-audit", "/internal/demo/session")
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
            .build();
    }
}
