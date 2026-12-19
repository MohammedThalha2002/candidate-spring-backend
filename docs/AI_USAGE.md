# AI usage

## 1. Tools used

- **Claude (Anthropic), Claude app** with a code-execution workspace: design, first implementation, tests, docs.
- **Claude Code (CLI)**: local setup, manual API testing, code clean-up and review fixes.
- **IntelliJ IDEA**: building, running and reading the code.

## 2. Where and how AI was used

| Area | How AI was used |
|---|---|
| Requirements breakdown | Turned the assignment into a feature list, an API shape and a data model |
| Implementation | Generated the first full version of the code: entity, Flyway migration, repository and Criteria specifications, service, controller, DTOs, exception handler, request-id filter, UUIDv7 generator |
| Tests | Generated the unit, web-slice and Testcontainers integration tests |
| Database checks | Applied the migration to a local PostgreSQL 16, loaded 200k synthetic rows and checked with `EXPLAIN ANALYZE` that the trigram and skill indexes are used (`docs/perf-check.sql`) |
| Local setup | Worked out how to run the app without Docker against my local Homebrew PostgreSQL 17 |
| Manual testing | Wrote `docs/api-test.sh`, a curl script that exercises every endpoint and the main error cases |
| Documentation | Drafted the README, the design doc and the structure of this file |

The first AI workspace could not download Maven dependencies, so it never compiled the code or ran the tests. I did the building, running and testing myself.

## 3. How I validated the output

- Ran the app locally against PostgreSQL 17 (not the 16 the AI assumed) and exercised every endpoint through Swagger UI and `docs/api-test.sh`. I checked each status code against what the API should return: 201, 200, 204, 400, 404 and 409.
- Reviewed the code against edge cases rather than only the happy path: two clients editing the same candidate, updating one skill out of many, and loading a page of search results. This review found the three problems in section 4.
- Rebuilt the whole project in IntelliJ after every change.
- Didn't trust the AI's test script blindly. Its stale-version check expected 409 but got 400. I traced it: the request was missing `status`, which `PUT` requires, so validation rejected it before the version check. The script was wrong, not the API, so I fixed the script.

## 4. Changes I made to the AI-generated output

Each fix below is a separate commit.

| Before (AI output) | After | Why |
|---|---|---|
| No concurrency control: `PUT` simply overwrote the row | Added a `version` column (new `V2__` migration) mapped with `@Version`. `PUT` must send the version it read; a stale version returns 409, and a commit that races past the check (`OptimisticLockingFailureException`) is also mapped to 409 | Without it, two recruiters editing the same candidate silently lose each other's changes (the lost-update problem) |
| `replaceSkills` assigned a new `Set` to the field | Mutates the managed collection with `retainAll` and `addAll` | A new collection makes Hibernate delete every skill row and re-insert them all on every update. Changing the collection in place lets it delete and insert only the skills that changed |
| Skills fetched `EAGER` | `LAZY` with `@BatchSize(100)` | Eager loading ran one extra query per candidate on a search page (N+1). Now a whole page's skills load in one query. This is safe because entities never leave the transactional service and `open-in-view` is off |
| Javadoc and comments on almost every class and field | Kept only comments that explain *why* or warn about something non-obvious | Most comments repeated what the code already says and would drift out of date |
| Curl script's stale-version request was missing `status` | Added `status` | See section 3 |

## 5. Where I chose not to follow an AI recommendation, and why

- **Editing an applied migration.** During the comment clean-up the AI also edited `V1__create_candidates.sql`. That edit was reverted and the original file kept: Flyway stores a checksum of every applied migration, comments included, so changing the file stops the app from starting on any database that has already run it. For the same reason, the `version` column went into a new `V2__` migration instead of being added to V1.
- **Comment-heavy style.** The AI's default was to document nearly everything. I chose a stricter rule (see section 4) because comments that only restate the code add reading cost without adding information.
