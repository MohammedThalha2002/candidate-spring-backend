package com.thalha.candidates.candidate;

import com.thalha.candidates.candidate.dto.CandidateFilter;
import com.thalha.candidates.candidate.dto.CandidateResponse;
import com.thalha.candidates.candidate.dto.CreateCandidateRequest;
import com.thalha.candidates.candidate.dto.PageQuery;
import com.thalha.candidates.candidate.dto.PageResponse;
import com.thalha.candidates.candidate.dto.UpdateCandidateRequest;
import io.swagger.v3.oas.annotations.Operation;
import org.springdoc.core.annotations.ParameterObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/candidates")
@Tag(name = "Candidates")
public class CandidateController {

    private final CandidateService service;

    public CandidateController(CandidateService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Create a candidate", description = "Returns 201 with a Location header. 409 if the email is already used.")
    public ResponseEntity<CandidateResponse> create(@Valid @RequestBody CreateCandidateRequest request) {
        CandidateResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a candidate by id")
    public CandidateResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a candidate's editable fields",
            description = "Send the version you last read. 409 if the candidate changed since then.")
    public CandidateResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateCandidateRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a candidate", description = "Soft delete. Returns 204, or 404 if it does not exist.")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @Operation(summary = "Search and filter candidates",
            description = "All filters are optional and combined with AND. Repeat status/skills or comma-separate them. "
                    + "skills matches candidates having ALL listed skills; status matches ANY listed status.")
    public PageResponse<CandidateResponse> search(@ParameterObject @Valid @ModelAttribute CandidateFilter filter,
                                                  @ParameterObject @Valid @ModelAttribute PageQuery pageQuery) {
        return service.search(filter, pageQuery);
    }
}
