package com.thalha.candidates.candidate.dto;

import com.thalha.candidates.candidate.CandidateStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CandidateResponse(
        UUID id,
        String firstName,
        String lastName,
        String email,
        String phone,
        String currentTitle,
        String currentCompany,
        String location,
        BigDecimal experienceYears,
        Integer noticePeriodDays,
        CandidateStatus status,
        List<String> skills,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
