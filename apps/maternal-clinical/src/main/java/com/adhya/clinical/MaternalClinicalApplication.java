package com.adhya.clinical;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MaternalClinicalApplication {
    public static void main(String[] args) {
        SpringApplication.run(MaternalClinicalApplication.class, args);
    }
}
