package com.adhya.careops;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@ActiveProfiles("test")
class CareOpsApplicationTests {
    @Test
    void contextLoads() {
        assertThat(true).isTrue();
    }
}
