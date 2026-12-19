#!/usr/bin/env bash
# Needs curl and jq, and the app running on BASE.

BASE="${BASE:-http://localhost:8080}"
API="$BASE/api/v1/candidates"
JSON='Content-Type: application/json'
# Unique emails so the script can be re-run without hitting 409 duplicate.
RUN=$(date +%s)

step() { printf '\n\033[1;34m== %s ==\033[0m\n' "$1"; }

step "1. Health check (expect 200, status UP)"
curl -s "$BASE/actuator/health"; echo

step "2. Create a candidate (expect 201 + Location header)"
CREATED=$(curl -s -X POST "$API" -H "$JSON" -d '{
  "firstName": "Asha",
  "lastName": "Rao",
  "email": "asha.rao.'"$RUN"'@example.com",
  "phone": "+91 98765 43210",
  "currentTitle": "Backend Engineer",
  "currentCompany": "Acme",
  "location": "Chennai",
  "experienceYears": 4.5,
  "noticePeriodDays": 30,
  "skills": ["Java", "Spring Boot", "PostgreSQL"]
}')
echo "$CREATED" | jq .
ID=$(echo "$CREATED" | jq -r .id)
echo "ID=$ID"

step "2b. Create two more candidates for search tests"
curl -s -X POST "$API" -H "$JSON" -d '{
  "firstName": "Ravi", "lastName": "Kumar", "email": "ravi.kumar.'"$RUN"'@example.com",
  "currentTitle": "Senior Backend Engineer", "location": "Bengaluru",
  "experienceYears": 7, "noticePeriodDays": 60, "status": "SCREENING",
  "skills": ["java", "kafka", "aws"]
}' | jq '{id, firstName, status}'
curl -s -X POST "$API" -H "$JSON" -d '{
  "firstName": "Meera", "lastName": "Iyer", "email": "meera.iyer.'"$RUN"'@example.com",
  "currentTitle": "Frontend Developer", "location": "Chennai",
  "experienceYears": 2, "noticePeriodDays": 15,
  "skills": ["react", "typescript"]
}' | jq '{id, firstName, status}'

step "3. Get by id (expect 200)"
curl -s "$API/$ID" | jq .

step "4. Update (PUT replaces all editable fields; status and version are required)"
VERSION=$(curl -s "$API/$ID" | jq -r .version)
curl -s -X PUT "$API/$ID" -H "$JSON" -d '{
  "firstName": "Asha",
  "lastName": "Rao",
  "email": "asha.rao.'"$RUN"'@example.com",
  "currentTitle": "Senior Backend Engineer",
  "location": "Chennai",
  "experienceYears": 5,
  "noticePeriodDays": 30,
  "status": "INTERVIEWING",
  "skills": ["java", "kafka"],
  "version": '"$VERSION"'
}' | jq '{id, status, skills, version}'

step "4b. Update with a stale version (expect 409)"
curl -s -X PUT "$API/$ID" -H "$JSON" -d '{
  "firstName": "Asha", "lastName": "Rao", "email": "asha.rao.'"$RUN"'@example.com",
  "status": "OFFERED", "version": '"$VERSION"'
}' | jq .

step "5. Search: everything, first page (default size 20, newest first)"
curl -s "$API" | jq '{totalElements, page, size, names: [.content[].firstName]}'

step "5b. Free-text search q=backend"
curl -s "$API?q=backend" | jq '[.content[] | {firstName, currentTitle}]'

step "5c. Must have ALL skills: java AND kafka"
curl -s "$API?skills=java,kafka" | jq '[.content[] | {firstName, skills}]'

step "5d. Status is any of NEW or SCREENING"
curl -s "$API?status=NEW,SCREENING" | jq '[.content[] | {firstName, status}]'

step "5e. Location contains 'chennai', experience 1-6 years, notice <= 30 days"
curl -s "$API?location=chennai&minExperience=1&maxExperience=6&maxNoticePeriod=30" \
  | jq '[.content[] | {firstName, location, experienceYears, noticePeriodDays}]'

step "5f. Sort by experience desc, 2 per page, page 0"
curl -s "$API?sort=experienceYears,desc&size=2&page=0" \
  | jq '{totalPages, hasNext, content: [.content[] | {firstName, experienceYears}]}'

step "6. Error cases"

echo "-- 6a. Missing required fields (expect 400 with field errors)"
curl -s -X POST "$API" -H "$JSON" -d '{"firstName": "", "email": "not-an-email"}' | jq .

echo "-- 6b. Duplicate email (expect 409)"
curl -s -X POST "$API" -H "$JSON" -d '{
  "firstName": "Asha", "lastName": "Again", "email": "asha.rao.'"$RUN"'@example.com"
}' | jq .

echo "-- 6c. Unknown field (expect 400: unknown properties are rejected)"
curl -s -X POST "$API" -H "$JSON" -d '{
  "firstName": "X", "lastName": "Y", "email": "x.'"$RUN"'@example.com", "id": "123"
}' | jq .

echo "-- 6d. Bad filter: minExperience > maxExperience (expect 400)"
curl -s "$API?minExperience=10&maxExperience=2" | jq .

echo "-- 6e. Unknown id (expect 404)"
curl -s "$API/00000000-0000-0000-0000-000000000000" | jq .

echo "-- 6f. Own request id is echoed back in X-Request-Id"
curl -s -i "$API/$ID" -H 'X-Request-Id: my-trace-123' | grep -i x-request-id

step "7. Delete (soft delete, expect 204), then get it again (expect 404)"
curl -s -o /dev/null -w 'DELETE -> %{http_code}\n' -X DELETE "$API/$ID"
curl -s -o /dev/null -w 'GET after delete -> %{http_code}\n' "$API/$ID"
