package com.thalha.candidates.candidate.dto;

import com.thalha.candidates.candidate.CandidateStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record CandidateFilter(
        @Size(max = 100) String q,
        List<CandidateStatus> status,
        @Size(max = 20) List<@Size(max = 50) String> skills,
        @Size(max = 150) String location,
        @DecimalMin("0.0") @DecimalMax("60.0") BigDecimal minExperience,
        @DecimalMin("0.0") @DecimalMax("60.0") BigDecimal maxExperience,
        @Min(0) @Max(365) Integer maxNoticePeriod
) {

    public static CandidateFilter empty() {
        return new CandidateFilter(null, null, null, null, null, null, null);
    }

    @AssertTrue(message = "minExperience must not be greater than maxExperience")
    public boolean isExperienceRangeValid() {
        return minExperience == null || maxExperience == null || minExperience.compareTo(maxExperience) <= 0;
    }
}
