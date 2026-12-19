package com.thalha.candidates.candidate;

import com.thalha.candidates.candidate.dto.CandidateResponse;
import com.thalha.candidates.candidate.dto.CreateCandidateRequest;
import com.thalha.candidates.candidate.dto.UpdateCandidateRequest;
import com.thalha.candidates.common.error.ConflictException;
import com.thalha.candidates.common.error.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CandidateServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

    @Mock
    private CandidateRepository repository;

    private CandidateService service;

    @BeforeEach
    void setUp() {
        service = new CandidateService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createNormalisesEmailAndSkillsAndDefaultsStatusToNew() {
        when(repository.existsByEmail("asha.rao@example.com")).thenReturn(false);
        when(repository.saveAndFlush(any(Candidate.class))).thenAnswer(inv -> inv.getArgument(0));

        CandidateResponse response = service.create(createRequest("  Asha.Rao@Example.com ", Set.of(" Java", "SPRING ", "java")));

        ArgumentCaptor<Candidate> saved = ArgumentCaptor.forClass(Candidate.class);
        verify(repository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("asha.rao@example.com");
        assertThat(saved.getValue().getSkills()).containsExactlyInAnyOrder("java", "spring");
        assertThat(saved.getValue().getId()).isNotNull();
        assertThat(response.status()).isEqualTo(CandidateStatus.NEW);
    }

    @Test
    void createRejectsDuplicateEmail() {
        when(repository.existsByEmail("asha.rao@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.create(createRequest("asha.rao@example.com", Set.of())))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("email already exists");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(id.toString());
    }

    @Test
    void updateRejectsStaleVersion() {
        Candidate existing = existingCandidate(3L);
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.update(existing.getId(), updateRequest("asha.rao@example.com", 2L)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("modified by someone else");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updateRejectsEmailOwnedByAnotherCandidate() {
        Candidate existing = existingCandidate(0L);
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));
        when(repository.existsByEmailAndIdNot("taken@example.com", existing.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.update(existing.getId(), updateRequest("taken@example.com", 0L)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateAppliesChanges() {
        Candidate existing = existingCandidate(0L);
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));
        when(repository.saveAndFlush(existing)).thenReturn(existing);

        CandidateResponse response = service.update(existing.getId(), updateRequest("asha.rao@example.com", 0L));

        assertThat(response.status()).isEqualTo(CandidateStatus.INTERVIEWING);
        assertThat(response.currentTitle()).isEqualTo("Staff Engineer");
        assertThat(response.skills()).containsExactly("go", "kafka");
    }

    @Test
    void deleteIsSoftAndUsesTheClock() {
        Candidate existing = existingCandidate(0L);
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));

        service.delete(existing.getId());

        assertThat(existing.getDeletedAt()).isEqualTo(NOW);
        verify(repository, never()).delete(any(Candidate.class));
    }

    @Test
    void deletedCandidateIsTreatedAsMissing() {
        Candidate deleted = existingCandidate(0L);
        deleted.markDeleted(NOW);
        when(repository.findById(deleted.getId())).thenReturn(Optional.of(deleted));

        assertThatThrownBy(() -> service.get(deleted.getId())).isInstanceOf(ResourceNotFoundException.class);
    }

    private static Candidate existingCandidate(long version) {
        Candidate candidate = Candidate.newCandidate();
        CandidateMapper.apply(createRequest("asha.rao@example.com", Set.of("java")), candidate);
        // version is managed by Hibernate in real runs; set it directly for the unit test.
        ReflectionTestUtils.setField(candidate, "version", version);
        return candidate;
    }

    private static CreateCandidateRequest createRequest(String email, Set<String> skills) {
        return new CreateCandidateRequest("Asha", "Rao", email, "+91 98765 43210", "Backend Engineer", "Acme",
                "Chennai", new BigDecimal("4.5"), 30, null, skills);
    }

    private static UpdateCandidateRequest updateRequest(String email, long version) {
        return new UpdateCandidateRequest("Asha", "Rao", email, null, "Staff Engineer", "Acme", "Bengaluru",
                new BigDecimal("5.0"), 60, CandidateStatus.INTERVIEWING, Set.of("Kafka", "Go"), version);
    }
}
