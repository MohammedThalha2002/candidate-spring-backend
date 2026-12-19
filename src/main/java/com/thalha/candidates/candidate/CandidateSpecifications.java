package com.thalha.candidates.candidate;

import com.thalha.candidates.candidate.dto.CandidateFilter;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

final class CandidateSpecifications {

    private static final char LIKE_ESCAPE = '\\';

    private CandidateSpecifications() {
    }

    static Specification<Candidate> matching(CandidateFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (hasText(filter.q())) {
                // search_text is already lower-cased by Postgres and has a trigram index.
                predicates.add(cb.like(root.<String>get("searchText"), containsPattern(filter.q()), LIKE_ESCAPE));
            }

            if (filter.status() != null && !filter.status().isEmpty()) {
                predicates.add(root.get("status").in(filter.status()));
            }

            if (hasText(filter.location())) {
                predicates.add(cb.like(cb.lower(root.<String>get("location")), containsPattern(filter.location()), LIKE_ESCAPE));
            }

            if (filter.minExperience() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<BigDecimal>get("experienceYears"), filter.minExperience()));
            }
            if (filter.maxExperience() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.<BigDecimal>get("experienceYears"), filter.maxExperience()));
            }

            if (filter.maxNoticePeriod() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.<Integer>get("noticePeriodDays"), filter.maxNoticePeriod()));
            }

            // "Has ALL these skills": one EXISTS sub-query per skill. A plain JOIN would duplicate
            // rows and break paging; EXISTS keeps one row per candidate and uses the skill index.
            Set<String> skills = CandidateMapper.normalizeSkills(filter.skills());
            for (String skill : skills) {
                Subquery<UUID> hasSkill = query.subquery(UUID.class);
                Root<Candidate> sub = hasSkill.from(Candidate.class);
                Join<Candidate, String> skillJoin = sub.join("skills");
                hasSkill.select(sub.<UUID>get("id"))
                        .where(cb.equal(sub.get("id"), root.get("id")), cb.equal(skillJoin, skill));
                predicates.add(cb.exists(hasSkill));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /**
     * Builds a "contains" LIKE pattern, escaping the user's own % and _ so they are matched
     * literally. Without this, searching for "_" would match every row.
     */
    static String containsPattern(String raw) {
        String escaped = raw.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
