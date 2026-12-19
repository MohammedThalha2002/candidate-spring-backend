package com.thalha.candidates.candidate;

import com.thalha.candidates.common.error.InvalidRequestException;
import org.springframework.data.domain.Sort;

import java.util.Locale;
import java.util.Map;

/**
 * Passing client input straight to {@code Sort.by(...)} would let callers sort on any entity
 * attribute, including ones without an index (slow full scans) or internal ones. Only fields that
 * are useful and indexed, or cheap enough, are allowed.
 */
final class CandidateSort {

    private static final Map<String, String> ALLOWED = Map.of(
            "createdAt", "createdAt",
            "updatedAt", "updatedAt",
            "firstName", "firstName",
            "lastName", "lastName",
            "experienceYears", "experienceYears",
            "noticePeriodDays", "noticePeriodDays");

    static final Sort DEFAULT = Sort.by(Sort.Direction.DESC, "createdAt");

    private CandidateSort() {
    }

    static Sort parse(String sortParam) {
        Sort primary = DEFAULT;
        if (sortParam != null && !sortParam.isBlank()) {
            String[] parts = sortParam.split(",");
            String attribute = ALLOWED.get(parts[0].strip());
            if (attribute == null) {
                throw new InvalidRequestException(
                        "sort", "unsupported sort field '" + parts[0].strip() + "', allowed: " + ALLOWED.keySet());
            }
            Sort.Direction direction = parts.length > 1
                    ? Sort.Direction.fromString(parts[1].strip().toUpperCase(Locale.ROOT))
                    : Sort.Direction.ASC;
            primary = Sort.by(direction, attribute);
        }
        // Tie-breaker on id so rows with equal sort values come back in a stable order across pages.
        return primary.and(Sort.by(Sort.Direction.DESC, "id"));
    }
}
