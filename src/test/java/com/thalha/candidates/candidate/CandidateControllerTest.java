package com.thalha.candidates.candidate;

import com.thalha.candidates.candidate.dto.CandidateResponse;
import com.thalha.candidates.candidate.dto.PageResponse;
import com.thalha.candidates.common.error.ConflictException;
import com.thalha.candidates.common.error.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CandidateController.class)
class CandidateControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CandidateService service;

    @Test
    void createWithInvalidBodyReturns400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/candidates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": "", "lastName": "Rao", "email": "not-an-email",
                                 "experienceYears": 99, "noticePeriodDays": -1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("firstName")))
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("email")))
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("experienceYears")))
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("noticePeriodDays")))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
        verifyNoInteractions(service);
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        mvc.perform(post("/api/v1/candidates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void unknownJsonFieldIsRejected() throws Exception {
        mvc.perform(post("/api/v1/candidates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": "Asha", "lastName": "Rao", "email": "asha@example.com",
                                 "id": "00000000-0000-0000-0000-000000000000"}
                                """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void invalidUuidInPathReturns400() throws Exception {
        mvc.perform(get("/api/v1/candidates/not-a-uuid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void notFoundReturns404ProblemDetail() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.get(id)).thenThrow(new ResourceNotFoundException("Candidate " + id + " not found"));

        mvc.perform(get("/api/v1/candidates/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Candidate " + id + " not found"))
                .andExpect(jsonPath("$.instance").value("/api/v1/candidates/" + id));
    }

    @Test
    void conflictReturns409() throws Exception {
        when(service.create(any())).thenThrow(new ConflictException("A candidate with this email already exists."));

        mvc.perform(post("/api/v1/candidates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": "Asha", "lastName": "Rao", "email": "asha@example.com"}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void unknownStatusFilterReturns400WithoutLeakingInternals() throws Exception {
        mvc.perform(get("/api/v1/candidates").param("status", "FOO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("status"))
                .andExpect(jsonPath("$.errors[0].message").value("invalid value"))
                .andExpect(content().string(not(containsString("CandidateStatus"))));
    }

    @Test
    void invertedExperienceRangeReturns400() throws Exception {
        mvc.perform(get("/api/v1/candidates").param("minExperience", "10").param("maxExperience", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("minExperience must not be greater than maxExperience"));
    }

    @Test
    void pageSizeAboveLimitReturns400() throws Exception {
        mvc.perform(get("/api/v1/candidates").param("size", "1000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void requestIdIsEchoedWhenProvided() throws Exception {
        when(service.search(any(), any())).thenReturn(
                new PageResponse<>(List.of(), 0, 20, 0, 0, false));

        mvc.perform(get("/api/v1/candidates").header("X-Request-Id", "trace-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "trace-123"));
    }

    @Test
    void createReturns201WithLocation() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.create(any())).thenReturn(new CandidateResponse(
                id, "Asha", "Rao", "asha@example.com", null, null, null, null, null, null,
                CandidateStatus.NEW, List.of(), 0L, null, null));

        mvc.perform(post("/api/v1/candidates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": "Asha", "lastName": "Rao", "email": "asha@example.com"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/v1/candidates/" + id)))
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    void deleteReturns204() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(delete("/api/v1/candidates/{id}", id))
                .andExpect(status().isNoContent());
        verify(service).delete(eq(id));
    }
}
