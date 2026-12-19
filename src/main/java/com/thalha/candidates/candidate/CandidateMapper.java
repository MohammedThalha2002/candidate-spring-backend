package com.thalha.candidates.candidate;

import com.thalha.candidates.candidate.dto.CandidateFields;
import com.thalha.candidates.candidate.dto.CandidateResponse;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

final class CandidateMapper {

    private CandidateMapper() {
    }

    static CandidateResponse toResponse(Candidate c) {
        return new CandidateResponse(
                c.getId(),
                c.getFirstName(),
                c.getLastName(),
                c.getEmail(),
                c.getPhone(),
                c.getCurrentTitle(),
                c.getCurrentCompany(),
                c.getLocation(),
                c.getExperienceYears(),
                c.getNoticePeriodDays(),
                c.getStatus(),
                c.getSkills().stream().sorted().toList(),
                c.getVersion(),
                c.getCreatedAt(),
                c.getUpdatedAt());
    }

    /** Status is left untouched when the request omits it. */
    static void apply(CandidateFields source, Candidate target) {
        target.setFirstName(source.firstName().strip());
        target.setLastName(source.lastName().strip());
        target.setEmail(normalizeEmail(source.email()));
        target.setPhone(blankToNull(source.phone()));
        target.setCurrentTitle(blankToNull(source.currentTitle()));
        target.setCurrentCompany(blankToNull(source.currentCompany()));
        target.setLocation(blankToNull(source.location()));
        target.setExperienceYears(source.experienceYears());
        target.setNoticePeriodDays(source.noticePeriodDays());
        if (source.status() != null) {
            target.setStatus(source.status());
        }
        target.replaceSkills(normalizeSkills(source.skills()));
    }

    static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    static Set<String> normalizeSkills(Iterable<String> skills) {
        Set<String> normalized = new LinkedHashSet<>();
        if (skills != null) {
            for (String skill : skills) {
                if (skill != null && !skill.isBlank()) {
                    normalized.add(normalizeSkill(skill));
                }
            }
        }
        return normalized;
    }

    static String normalizeSkill(String skill) {
        return skill.strip().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
