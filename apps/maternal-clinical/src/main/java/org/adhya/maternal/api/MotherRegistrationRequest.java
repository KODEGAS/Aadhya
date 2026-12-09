package org.adhya.maternal.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record MotherRegistrationRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9.-]+") String clinicId,
        @NotBlank @Size(max = 120) String familyName,
        @NotEmpty List<@NotBlank @Size(max = 120) String> givenNames,
        LocalDate birthDate,
        @Pattern(regexp = "male|female|other|unknown") String gender,
        @Size(max = 32) String phone) {
}
