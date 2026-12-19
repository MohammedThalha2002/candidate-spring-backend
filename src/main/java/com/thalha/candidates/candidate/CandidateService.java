package com.thalha.candidates.candidate;

import com.thalha.candidates.candidate.dto.CandidateFilter;
import com.thalha.candidates.candidate.dto.CandidateResponse;
import com.thalha.candidates.candidate.dto.CreateCandidateRequest;
import com.thalha.candidates.candidate.dto.PageQuery;
import com.thalha.candidates.candidate.dto.PageResponse;
import com.thalha.candidates.candidate.dto.UpdateCandidateRequest;
import com.thalha.candidates.common.error.ConflictException;
import com.thalha.candidates.common.error.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Service
public class CandidateService {

    private static final Logger log = LoggerFactory.getLogger(CandidateService.class);

    private final CandidateRepository repository;
    private final Clock clock;

    public CandidateService(CandidateRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public CandidateResponse create(CreateCandidateRequest request) {
        String email = CandidateMapper.normalizeEmail(request.email());
        if (repository.existsByEmail(email)) {
            throw duplicateEmail();
        }
        Candidate candidate = Candidate.newCandidate();
        CandidateMapper.apply(request, candidate);
        // Flush now so a unique-index violation (e.g. a concurrent create with the same email)
        // surfaces here as an exception, and so the response carries the DB-assigned timestamps.
        Candidate saved = repository.saveAndFlush(candidate);
        log.info("Created candidate id={}", saved.getId());
        return CandidateMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public CandidateResponse get(UUID id) {
        return CandidateMapper.toResponse(load(id));
    }

    @Transactional
    public CandidateResponse update(UUID id, UpdateCandidateRequest request) {
        Candidate candidate = load(id);
        if (!candidate.getVersion().equals(request.version())) {
            throw new ConflictException("The candidate was modified by someone else (current version "
                    + candidate.getVersion() + "). Reload it and try again.");
        }
        String email = CandidateMapper.normalizeEmail(request.email());
        if (!email.equals(candidate.getEmail()) && repository.existsByEmailAndIdNot(email, id)) {
            throw duplicateEmail();
        }
        CandidateMapper.apply(request, candidate);
        Candidate saved = repository.saveAndFlush(candidate);
        log.info("Updated candidate id={} version={}", id, saved.getVersion());
        return CandidateMapper.toResponse(saved);
    }

    @Transactional
    public void delete(UUID id) {
        Candidate candidate = load(id);
        candidate.markDeleted(clock.instant());
        log.info("Deleted candidate id={}", id);
    }

    @Transactional(readOnly = true)
    public PageResponse<CandidateResponse> search(CandidateFilter filter, PageQuery pageQuery) {
        PageRequest pageRequest = PageRequest.of(
                pageQuery.pageOrDefault(), pageQuery.sizeOrDefault(), CandidateSort.parse(pageQuery.sort()));
        Page<Candidate> page = repository.findAll(CandidateSpecifications.matching(filter), pageRequest);
        return PageResponse.from(page, CandidateMapper::toResponse);
    }

    private Candidate load(UUID id) {
        // @SQLRestriction already hides deleted rows; the extra check guards the case where a
        // deleted entity is still in the persistence context of the current transaction.
        return repository.findById(id)
                .filter(candidate -> candidate.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate " + id + " not found"));
    }

    private static ConflictException duplicateEmail() {
        return new ConflictException("A candidate with this email already exists.");
    }
}
