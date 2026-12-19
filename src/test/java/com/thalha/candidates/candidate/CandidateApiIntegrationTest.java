package com.thalha.candidates.candidate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The database is a throwaway Postgres 16 started by Testcontainers (Docker required). To run
 * against an existing Postgres instead (for example in CI without Docker), set
 * {@code TEST_DB_URL}, {@code TEST_DB_USERNAME} and {@code TEST_DB_PASSWORD}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CandidateApiIntegrationTest {

    private static PostgreSQLContainer<?> postgres;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        String externalUrl = System.getenv("TEST_DB_URL");
        if (externalUrl != null && !externalUrl.isBlank()) {
            registry.add("spring.datasource.url", () -> externalUrl);
            registry.add("spring.datasource.username", () -> System.getenv("TEST_DB_USERNAME"));
            registry.add("spring.datasource.password", () -> System.getenv("TEST_DB_PASSWORD"));
            return;
        }
        if (postgres == null) {
            postgres = new PostgreSQLContainer<>("postgres:16-alpine");
            postgres.start(); // stopped automatically by Testcontainers when the JVM exits
        }
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("TRUNCATE candidates CASCADE");
    }

    @Test
    void fullLifecycle_createReadUpdateDelete() throws Exception {
        JsonNode created = create("""
                {"firstName": "Asha", "lastName": "Rao", "email": "Asha.Rao@Example.com",
                 "currentTitle": "Backend Engineer", "location": "Chennai",
                 "experienceYears": 4.5, "noticePeriodDays": 30, "skills": ["Java", "Spring", "java"]}
                """);
        String id = created.get("id").asText();
        assertThat(created.get("email").asText()).isEqualTo("asha.rao@example.com");
        assertThat(created.get("status").asText()).isEqualTo("NEW");
        assertThat(created.get("version").asLong()).isZero();
        assertThat(created.hasNonNull("createdAt")).isTrue();

        mvc.perform(get("/api/v1/candidates/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills", containsInAnyOrder("java", "spring")));

        mvc.perform(put("/api/v1/candidates/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": "Asha", "lastName": "Rao", "email": "asha.rao@example.com",
                                 "currentTitle": "Senior Backend Engineer", "location": "Bengaluru",
                                 "experienceYears": 5, "noticePeriodDays": 15, "status": "INTERVIEWING",
                                 "skills": ["java", "kafka"], "version": 0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTitle").value("Senior Backend Engineer"))
                .andExpect(jsonPath("$.status").value("INTERVIEWING"))
                .andExpect(jsonPath("$.skills", containsInAnyOrder("java", "kafka")))
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(delete("/api/v1/candidates/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/candidates/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/candidates/{id}", id)).andExpect(status().isNotFound());

        // Soft delete: the row is still in the table, just hidden.
        Integer rows = jdbc.queryForObject("SELECT count(*) FROM candidates WHERE id = ?::uuid", Integer.class, id);
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void updateWithStaleVersionReturns409() throws Exception {
        String id = create(candidate("Asha", "asha@example.com", "NEW", 3, List.of("java"))).get("id").asText();
        String update = """
                {"firstName": "Asha", "lastName": "Rao", "email": "asha@example.com",
                 "status": "SCREENING", "version": %d}
                """;

        mvc.perform(put("/api/v1/candidates/{id}", id).contentType(MediaType.APPLICATION_JSON).content(update.formatted(0)))
                .andExpect(status().isOk());
        // A second client still holding version 0 must not overwrite the first client's change.
        mvc.perform(put("/api/v1/candidates/{id}", id).contentType(MediaType.APPLICATION_JSON).content(update.formatted(0)))
                .andExpect(status().isConflict());
    }

    @Test
    void duplicateEmailIsRejectedCaseInsensitively_butAllowedAfterDelete() throws Exception {
        String id = create(candidate("Asha", "asha@example.com", "NEW", 3, List.of())).get("id").asText();

        mvc.perform(post("/api/v1/candidates").contentType(MediaType.APPLICATION_JSON)
                        .content(candidate("Other", "ASHA@example.com", "NEW", 1, List.of())))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/v1/candidates/{id}", id)).andExpect(status().isNoContent());

        mvc.perform(post("/api/v1/candidates").contentType(MediaType.APPLICATION_JSON)
                        .content(candidate("Asha", "asha@example.com", "NEW", 3, List.of())))
                .andExpect(status().isCreated());
    }

    @Test
    void filtersCombineWithAnd_andSkillsMustAllMatch() throws Exception {
        create(candidate("Asha", "asha@example.com", "SCREENING", 5, List.of("java", "spring", "kafka")));
        create(candidate("Bala", "bala@example.com", "SCREENING", 2, List.of("java", "spring")));
        create(candidate("Chitra", "chitra@example.com", "HIRED", 8, List.of("java", "kafka")));
        create(candidate("Dev", "dev@example.com", "NEW", 6, List.of("python")));

        assertNames(search("skills=java&skills=kafka"), "Asha", "Chitra");
        assertNames(search("skills=java,kafka"), "Asha", "Chitra");
        assertNames(search("status=SCREENING&status=HIRED&minExperience=3"), "Asha", "Chitra");
        assertNames(search("status=SCREENING&minExperience=3&maxExperience=6"), "Asha");
        assertNames(search("q=CHITRA"), "Chitra");
        assertNames(search("location=chen"), "Asha", "Bala", "Chitra", "Dev");
        assertNames(search("skills=rust"));
    }

    @Test
    void likeWildcardsInSearchAreMatchedLiterally() throws Exception {
        create(candidate("Asha", "asha@example.com", "NEW", 1, List.of()));
        create(candidate("Under_score", "under@example.com", "NEW", 1, List.of()));

        assertNames(search("q=_"), "Under_score");
        assertNames(search("q=%"));
    }

    @Test
    void pagingAndSorting() throws Exception {
        create(candidate("Asha", "asha@example.com", "NEW", 5, List.of()));
        create(candidate("Bala", "bala@example.com", "NEW", 2, List.of()));
        create(candidate("Chitra", "chitra@example.com", "NEW", 8, List.of()));

        mvc.perform(get("/api/v1/candidates?sort=experienceYears,desc&size=2&page=0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].firstName").value("Chitra"))
                .andExpect(jsonPath("$.content[1].firstName").value("Asha"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));

        mvc.perform(get("/api/v1/candidates?sort=experienceYears,desc&size=2&page=1"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].firstName").value("Bala"));

        mvc.perform(get("/api/v1/candidates?sort=email"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }


    private JsonNode create(String body) throws Exception {
        String response = mvc.perform(post("/api/v1/candidates").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    /** Takes a raw, unencoded query string such as {@code "skills=java&q=_"}. */
    private ResultActions search(String query) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/v1/candidates").param("size", "100");
        for (String pair : query.split("&")) {
            String[] keyValue = pair.split("=", 2);
            request.param(keyValue[0], keyValue[1]);
        }
        return mvc.perform(request).andExpect(status().isOk());
    }

    private void assertNames(ResultActions result, String... expected) throws Exception {
        JsonNode page = json.readTree(result.andReturn().getResponse().getContentAsString());
        List<String> names = new ArrayList<>();
        page.get("content").forEach(c -> names.add(c.get("firstName").asText()));
        assertThat(names).containsExactlyInAnyOrder(expected);
    }

    private static String candidate(String firstName, String email, String status, int experience, List<String> skills)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("firstName", firstName);
        body.put("lastName", "Kumar");
        body.put("email", email);
        body.put("currentTitle", "Software Engineer");
        body.put("currentCompany", "Acme");
        body.put("location", "Chennai");
        body.put("experienceYears", experience);
        body.put("noticePeriodDays", 30);
        body.put("status", status);
        body.put("skills", skills);
        return new ObjectMapper().writeValueAsString(body);
    }
}
