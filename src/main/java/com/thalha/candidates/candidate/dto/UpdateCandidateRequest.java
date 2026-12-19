package com.thalha.candidates.candidate.dto;

import com.thalha.candidates.candidate.CandidateStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Set;

/**
 * {@code version} must be the version the client last read. If someone else updated the
 * candidate in between, the request fails with 409 instead of silently overwriting their change.
 */
public record UpdateCandidateRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Email @Size(max = 254) String email,
        @Size(max = 20) @Pattern(regexp = CandidateFields.PHONE_REGEX, message = CandidateFields.PHONE_MESSAGE) String phone,
        @Size(max = 150) String currentTitle,
        @Size(max = 150) String currentCompany,
        @Size(max = 150) String location,
        @DecimalMin("0.0") @DecimalMax("60.0") @Digits(integer = 2, fraction = 1) BigDecimal experienceYears,
        @Min(0) @Max(365) Integer noticePeriodDays,
        @NotNull CandidateStatus status,
        @Size(max = CandidateFields.MAX_SKILLS) Set<@NotBlank @Size(max = 50) String> skills,
        @NotNull @Min(0) Long version
) implements CandidateFields {
}
