# Design

## 1. Problem and scope

Recruiters need to keep candidate records and find the right people quickly: "Java + Kafka engineers in Chennai with 3–6 years and under 30 days' notice". The service covers:

- CRUD on candidates
- Free-text search, plus filters that can be combined
- Validation and clear errors
- Persistence, automated tests, and a path to much larger scale

Out of scope for this version: authentication, multi-tenancy, resumes/attachments, and audit history. Section 9 says how each would be added.

## 2. Architecture

A single Spring Boot service with a layered, package-by-feature structure:

```
HTTP ─► RequestIdFilter ─► CandidateController ─► CandidateService ─► CandidateRepository ─► PostgreSQL
            (request id,       (binding,             (business rules,     (Spring Data JPA +
             access log)        validation,           transactions,        Criteria/Specifications)
                                status codes)         DTO mapping)
                    GlobalExceptionHandler turns every exception into a problem-details response
```

- **Controller:** HTTP concerns only (binding, `@Valid`, status codes, `Location` header).
- **Service:** the rules (unique email, optimistic locking, soft delete, normalisation). One transaction per method. Entities never leave the service; it returns DTOs. This keeps lazy-loading inside the transaction and lets `spring.jpa.open-in-view` stay off.
- **Repository + Specifications:** dynamic queries are built with the JPA Criteria API, so every value is a bound parameter.
- **Package by feature** (`candidate/`) instead of by layer, so adding a feature like `job/` or `application/` doesn't mean touching five folders.

Why not microservices: one bounded context with one table group doesn't justify network calls, distributed transactions and extra ops. Section 8 says where the seams would be if it grows.

## 3. Data model

```
candidates                                     candidate_skills
───────────────────────────────────────        ─────────────────────────
id                 uuid  PK (UUIDv7)           candidate_id uuid FK ─┐ PK
version            bigint (optimistic lock)    skill        varchar(50) ┘
first_name, last_name   varchar(100) not null
email              varchar(254) not null       index (skill, candidate_id)
phone, current_title, current_company, location
experience_years   numeric(3,1)  0–60
notice_period_days int           0–365
status             varchar(20)   enum check
created_at, updated_at, deleted_at  timestamptz
search_text        text GENERATED (lower(name, email, title, company))
```

Decisions:

| Decision | Why | Trade-off |
|---|---|---|
| **UUIDv7 primary keys**, generated in the app | Not guessable (unlike 1, 2, 3…), so ids can't be enumerated. Time-ordered, so inserts append to the end of the B-tree instead of random pages like UUIDv4. The app knows the id before insert. | 16 bytes instead of 8 |
| **Skills in a separate table** | "Has skill X" is an indexed lookup; it's normalised; a skills catalogue can be added later | One more query per page (batched, see §6) |
| **Email unique only among non-deleted rows** (partial unique index) | Soft-deleting a candidate shouldn't block re-adding them | The rule is enforced by the DB index; the service also checks first to give a friendly 409 |
| **Soft delete** (`deleted_at`) | Recruiting data is often needed for audit or recovery; accidental deletes can be undone | Rows accumulate; would need a purge/archival job and GDPR hard-delete (see §9) |
| **`search_text` generated column** | One lower-cased column to search, kept in sync by Postgres, with a trigram index | Postgres-specific |
| **Status as text + CHECK** instead of a Postgres enum | Adding a status is a simple migration | Slightly more storage |
| **Flyway owns the schema**, `ddl-auto=none` | Schema changes are reviewed SQL, versioned and repeatable; Hibernate never alters a production DB | Entity and SQL must be kept in sync by hand (integration tests catch drift) |
| **Normalise on write** (trim, lower-case email and skills) | "Java" and "java " are the same skill; `A@x.com` and `a@x.com` are the same person | Original casing of skills isn't kept |

## 4. API design

- Resource-oriented REST under `/api/v1` (versioned from day one).
- `POST` returns **201 + `Location`**; `DELETE` returns **204**; missing → **404**; conflicts → **409**; bad input → **400**.
- **`PUT` is a full replacement** of editable fields and must carry the `version` the client last read. If it doesn't match, the client gets 409 instead of silently overwriting someone else's edit (the lost-update problem). Hibernate's `@Version` also guards against two requests racing at the same moment.
- **Separate request and response DTOs** (Java records), never the entity. Clients can't set `id`, `version` or timestamps, and unknown JSON fields are rejected (`fail-on-unknown-properties`), which blocks mass-assignment and catches typos.
- **Search is `GET` with query parameters.** It's cacheable and bookmarkable, and filters bind into a validated `CandidateFilter` record.
  - Different filters combine with AND.
  - `status` matches *any* listed value, because a candidate has one status.
  - `skills` matches candidates having *all* listed skills, because "Java and Kafka" is what a recruiter means.
- **Paging is mandatory and capped at 100 per page**, so no request can pull the whole table.
- **Sorting uses an allow-list.** Raw input never reaches `Sort.by(...)`, so clients can't sort on unindexed or internal fields. `id` is always added as a tie-breaker so page boundaries are stable.
- **Errors use RFC 9457 problem details** with field-level `errors` and a `requestId`.

## 5. Search and filtering

`CandidateSpecifications` builds one SQL query from whichever filters are present:

- **Free text (`q`):** `search_text LIKE '%term%'`, served by a **pg_trgm GIN index**, so "contains" doesn't need a full table scan.
- **User input is escaped before it goes into LIKE.** Without escaping, `q=_` or `q=%` would match every row.
- **Skills:** one `EXISTS (…)` sub-query per skill. A plain `JOIN` would return one row per matching skill, which breaks paging and counts. `EXISTS` keeps one row per candidate and uses the `(candidate_id, skill)` primary key.
- **Ranges and equality** on experience, notice period and status use B-tree indexes. Common filters are partial indexes on `deleted_at IS NULL`, so deleted rows cost nothing.

Measured with 200k synthetic candidates on PostgreSQL 16 (`docs/perf-check.sql` reproduces it):

- The trigram index served the free-text search.
- The "status + has java AND go, newest first, first page" query ran in about 1 ms using only index scans.

## 6. Performance

- **No N+1 queries:** skills are lazy, with `@BatchSize(100)`, so a page of 20 candidates loads all their skills in one extra query.
- **`open-in-view` is off:** DB connections are held only for the duration of the service method, not while JSON is written.
- **JDBC batching** is on for inserts and updates.
- **`saveAndFlush` on writes:** constraint violations surface inside the service and timestamps are populated before mapping.
- **HikariCP pool** size is configurable (`DB_POOL_SIZE`).

## 7. Security, error handling and logging

**Security**

- All SQL is parameterised (Criteria API); LIKE wildcards are escaped.
- The sort fields come from an allow-list, and page size is capped.
- Input is validated on length, format and range; the database repeats key rules (CHECK constraints, NOT NULL, unique index) as a second line of defence.
- Unknown JSON fields are rejected. Ids are non-enumerable UUIDs.
- Responses never contain stack traces, SQL or class names. Type-conversion errors are reduced to "invalid value".
- Logs contain ids, not personal data: no emails or names. The access log records the path without the query string, since search parameters can contain names.
- The container runs as a non-root user on a JRE-only image.
- **Not done: authentication and authorisation.** This is the first thing to add before any real use (§9).

**Error handling:** a single `GlobalExceptionHandler`:

| Exception | Response |
|---|---|
| Bean Validation | 400 with a list of field errors |
| Malformed JSON, bad UUID, wrong type, unknown route or method | 400 / 404 / 405, via Spring's handler, same format |
| `ResourceNotFoundException` | 404 |
| Duplicate email (checked in the service, or caught from the unique index), stale version, `OptimisticLockingFailureException` | 409 |
| Anything else | 500 with a generic message; full stack trace logged with the request id |

**Logging:**

- SLF4J/Logback. Every line carries the `requestId` (MDC) set by `RequestIdFilter`, which also returns it as `X-Request-Id` and writes one access line per request (method, path, status, duration).
- Business events (created, updated, deleted) are logged at INFO, by id only.
- In production I'd switch to JSON logs and ship them to a central store.

## 8. Testing

| Layer | Class | What it proves | Needs |
|---|---|---|---|
| Unit | `CandidateServiceTest` | Rules: normalisation, duplicate email, stale version, soft delete, deleted = missing | Nothing (Mockito) |
| Unit | `UuidV7Test` | Version/variant bits, timestamp layout, ordering, no collisions | Nothing |
| Web slice | `CandidateControllerTest` | Status codes, validation messages, problem-details shape, no internal leaks, request id, `Location` | Nothing (`@WebMvcTest`) |
| Integration | `CandidateApiIntegrationTest` | Full stack on real Postgres: migrations, CRUD lifecycle, optimistic locking, partial unique index, every filter, ALL-skills logic, LIKE escaping, paging and sorting | Docker (Testcontainers) or `TEST_DB_URL` |

**Why real Postgres instead of H2:** the design relies on Postgres features (generated columns, partial and trigram indexes). H2 would either fail on them or pass tests that break in production.

## 9. Evolving for much larger scale

Rough stages, in the order I'd do them. Each is triggered by a measured need, not done up front.

**Stage 1: millions of rows, one database**

- **Keyset (cursor) pagination** instead of `OFFSET`. `OFFSET 100000` still reads 100k rows; `WHERE (created_at, id) < (:lastCreatedAt, :lastId)` stays fast at any depth. The API returns a `nextCursor`.
- **Drop the exact total count** on deep or unfiltered searches (`COUNT(*)` gets slow), or return an estimate. The response shape already has `hasNext`, which a slice query can serve.
- **Add composite and partial indexes** for the filter combinations real users run, based on `pg_stat_statements`, not guesses.
- **Purge or archive** soft-deleted rows on a schedule.

**Stage 2: many concurrent users**

- **Run stateless app instances** behind a load balancer and scale horizontally. Nothing is kept in memory between requests, so this works as is.
- **Read replicas:** route `@Transactional(readOnly = true)` (all searches) to replicas and writes to the primary.
- **Pool sizing and PgBouncer** in front of Postgres so many instances don't exhaust connections.
- **Cache** hot single-candidate reads in Redis, keyed by id, evicted on update. Search results are poor cache candidates because there are too many combinations.
- **Rate limiting** per client at the gateway.

**Stage 3: search becomes the product**

- **Move search to OpenSearch/Elasticsearch:** relevance ranking, typo tolerance, synonyms ("JS" = "JavaScript"), facets ("Java (1,204)"), full-text resume search. Postgres stays the source of truth.
- **Keep the index in sync with a transactional outbox:**
  - Write the candidate and an outbox row in the same transaction.
  - A relay (or Debezium CDC) publishes them to Kafka.
  - An indexer consumes and updates OpenSearch.
  - This avoids dual-write inconsistency (DB committed, index update lost). The trade-off is that search becomes eventually consistent, typically within a second.

**Stage 4: multi-tenant SaaS at large scale**

- **Tenant isolation:**
  - Add `tenant_id` to every table and index.
  - Enforce it with Postgres Row-Level Security, so a missed `WHERE` clause can't leak another agency's candidates.
- **Shard by `tenant_id`** (for example with Citus) when one primary can't take the write volume.
  - Large tenants can get dedicated shards.
  - UUIDv7 ids are already globally unique, so no id coordination is needed.
- **Split services along real boundaries** (candidates, jobs, pipeline/applications, search) once separate teams own them and they need to scale independently.
- **Async heavy work:** resume parsing and bulk imports run on queues.

**Cross-cutting, needed before real users at any stage:**

- **Authentication:** OAuth2/OIDC with JWT via Spring Security.
- **Authorisation:** role- and tenant-based.
- **Audit log:** who changed what (Hibernate Envers or an outbox).
- **GDPR:** hard delete or anonymisation on request.
- **Observability:** Micrometer metrics and OpenTelemetry tracing.

## 10. Known limitations

- No authentication or authorisation (see §9).
- `OFFSET` paging and exact counts degrade on very deep pages (see §9, stage 1).
- Contains-search has no relevance ranking or typo tolerance (see §9, stage 3).
- `PUT` needs the full object. `PATCH` (JSON Merge Patch) could be added for partial updates such as a status change.
- UUIDv7 ordering is only guaranteed across milliseconds, not within the same millisecond. That's fine for index locality; the API never relies on id order for business meaning.
