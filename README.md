# Candidate Service

A Spring Boot REST service to create, read, update, delete, search and filter candidates, backed by PostgreSQL.

- **Stack:** Java 21, Spring Boot 3.5, Spring Data JPA (Hibernate 6), PostgreSQL 16, Flyway, Bean Validation, springdoc-openapi
- **Tests:** JUnit 5, Mockito, MockMvc, Testcontainers
- **Docs:** [Design](docs/DESIGN.md) · [AI usage](docs/AI_USAGE.md)

## Run it

### Option 1: everything in Docker (easiest)

Needs Docker only.

```bash
docker compose up --build
```

The API is on http://localhost:8080 and Swagger UI on http://localhost:8080/swagger-ui.html.

### Option 2: app on your machine, database in Docker

Needs Java 21 and Maven 3.9+.

```bash
docker compose up -d db
mvn spring-boot:run
```

### Option 3: your own PostgreSQL

Create a database and user, then point the app at it:

```bash
export DB_URL=jdbc:postgresql://localhost:5432/candidates
export DB_USERNAME=candidates
export DB_PASSWORD=candidates
mvn spring-boot:run
```

The user must own the database (Flyway creates the tables and the `pg_trgm` extension on start-up).

| Variable       | Default                                         |
|----------------|-------------------------------------------------|
| `DB_URL`       | `jdbc:postgresql://localhost:5432/candidates`   |
| `DB_USERNAME`  | `candidates`                                    |
| `DB_PASSWORD`  | `candidates`                                    |
| `DB_POOL_SIZE` | `10`                                            |
| `PORT`         | `8080`                                          |

## Run the tests

```bash
mvn verify
```

- Unit and web-layer tests need nothing.
- `CandidateApiIntegrationTest` starts a throwaway PostgreSQL 16 with Testcontainers, so **Docker must be running**.
  Without Docker, point it at any empty Postgres you own:
  ```bash
  TEST_DB_URL=jdbc:postgresql://localhost:5432/candidates_test TEST_DB_USERNAME=candidates TEST_DB_PASSWORD=candidates mvn verify
  ```
- Coverage report: `target/site/jacoco/index.html`.

## API

Base path: `/api/v1/candidates`. Full, interactive spec: `/swagger-ui.html` (raw OpenAPI JSON at `/v3/api-docs`).

| Method   | Path                          | Result                                               |
|----------|-------------------------------|------------------------------------------------------|
| `POST`   | `/api/v1/candidates`          | 201 + `Location` header, 400 invalid, 409 duplicate email |
| `GET`    | `/api/v1/candidates/{id}`     | 200, 404                                             |
| `PUT`    | `/api/v1/candidates/{id}`     | 200, 400, 404, 409 duplicate email or stale `version` |
| `DELETE` | `/api/v1/candidates/{id}`     | 204, 404 (soft delete)                               |
| `GET`    | `/api/v1/candidates?…`        | 200 paged search                                     |

### Create

```bash
curl -i -X POST localhost:8080/api/v1/candidates \
  -H 'Content-Type: application/json' \
  -d '{
        "firstName": "Asha", "lastName": "Rao", "email": "asha.rao@example.com",
        "phone": "+91 98765 43210", "currentTitle": "Backend Engineer", "currentCompany": "Acme",
        "location": "Chennai", "experienceYears": 4.5, "noticePeriodDays": 30,
        "skills": ["Java", "Spring Boot", "PostgreSQL"]
      }'
```

Only `firstName`, `lastName` and `email` are required. `status` defaults to `NEW`. Email and skills are trimmed and lower-cased.

### Update

`PUT` replaces all editable fields. Send back the `version` you last read; if someone changed the candidate since, you get 409 instead of overwriting their change.

```bash
curl -X PUT localhost:8080/api/v1/candidates/{id} \
  -H 'Content-Type: application/json' \
  -d '{ "firstName": "Asha", "lastName": "Rao", "email": "asha.rao@example.com",
        "status": "INTERVIEWING", "skills": ["java", "kafka"], "version": 0 }'
```

### Search and filter

All parameters are optional and are combined with AND.

| Parameter         | Meaning                                                                  | Example                    |
|-------------------|--------------------------------------------------------------------------|----------------------------|
| `q`               | Contains-match on name, email, title and company (case-insensitive)      | `q=backend`                |
| `status`          | Any of these statuses (repeat or comma-separate)                         | `status=NEW,SCREENING`     |
| `skills`          | Has **all** of these skills (repeat or comma-separate)                   | `skills=java&skills=kafka` |
| `location`        | Contains-match, case-insensitive                                         | `location=chennai`         |
| `minExperience`   | Years of experience ≥                                                    | `minExperience=3`          |
| `maxExperience`   | Years of experience ≤                                                    | `maxExperience=7.5`        |
| `maxNoticePeriod` | Notice period in days ≤                                                  | `maxNoticePeriod=30`       |
| `page`, `size`    | Zero-based page, 1–100 per page (default 0, 20)                          | `page=1&size=50`           |
| `sort`            | `createdAt`, `updatedAt`, `firstName`, `lastName`, `experienceYears`, `noticePeriodDays`, optional `,asc`/`,desc` (default `createdAt,desc`) | `sort=experienceYears,desc` |

```bash
curl 'localhost:8080/api/v1/candidates?skills=java,kafka&status=SCREENING&minExperience=3&sort=experienceYears,desc'
```

Response:

```json
{
  "content": [ { "id": "…", "firstName": "Asha", "…": "…" } ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1, "hasNext": false
}
```

### Errors

Every error uses the RFC 9457 problem-details format (`application/problem+json`):

```json
{
  "type": "about:blank",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more fields are invalid.",
  "instance": "/api/v1/candidates",
  "requestId": "6f1c…",
  "errors": [ { "field": "email", "message": "must be a well-formed email address" } ]
}
```

`requestId` also comes back in the `X-Request-Id` header and appears on every log line for that request. Send your own `X-Request-Id` to correlate with an upstream system.

## Project layout

```
src/main/java/com/thalha/candidates
├── candidate/            # the feature: controller, service, entity, repository, query building
│   └── dto/              # request/response records, kept apart from the entity
├── common/
│   ├── error/            # exceptions + global handler (problem details)
│   ├── web/              # request-id / access-log filter
│   └── id/               # time-ordered UUIDv7 generator
└── config/               # Clock and OpenAPI beans
src/main/resources/db/migration   # Flyway SQL: the single source of truth for the schema
docs/                              # design doc, AI usage doc, index check script
```

## Health

`GET /actuator/health` (with `/actuator/health/liveness` and `/readiness` for Kubernetes probes).
# candidate-spring-backend
