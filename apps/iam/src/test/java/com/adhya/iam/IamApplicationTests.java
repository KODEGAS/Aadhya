package com.adhya.iam;

import static org.assertj.core.api.Assertions.assertThat;

import com.adhya.iam.config.PasswordConfig;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class IamApplicationTests {

    @Test
    void passwordEncoderStoresOnlyOneWayArgon2Hash() {
        PasswordEncoder encoder = new PasswordConfig().passwordEncoder();
        String rawPassword = "Synthetic-Only-Password-123!";

        String encoded = encoder.encode(rawPassword);

        assertThat(encoded).isNotEqualTo(rawPassword);
        assertThat(encoded).startsWith("$argon2id$");
        assertThat(encoder.matches(rawPassword, encoded)).isTrue();
        assertThat(encoder.matches("wrong-password", encoded)).isFalse();
    }
}
