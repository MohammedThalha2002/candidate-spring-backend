-- Quick check that the indexes are used at realistic volume.
-- Run against an EMPTY, migrated database (start the app once, or apply V1 by hand):
--   psql -h localhost -U candidates -d candidates -f docs/perf-check.sql
-- It inserts 200k synthetic candidates, so do not run it against real data.

INSERT INTO candidates (id, first_name, last_name, email, current_title, location, experience_years,
                        notice_period_days, status, created_at, updated_at)
SELECT gen_random_uuid(), 'First' || g, 'Last' || g, 'user' || g || '@example.com',
       (ARRAY ['Backend Engineer','Android Engineer','Data Analyst','Product Manager'])[1 + g % 4],
       (ARRAY ['Chennai','Bengaluru','Pune','Hyderabad'])[1 + g % 4],
       (g % 150) / 10.0, g % 120,
       (ARRAY ['NEW','SCREENING','INTERVIEWING','HIRED'])[1 + g % 4],
       now() - (g || ' minutes')::interval, now()
FROM generate_series(1, 200000) g;

INSERT INTO candidate_skills
SELECT id, s
FROM candidates, unnest(ARRAY ['java','kotlin','python','go']) s
WHERE random() < 0.3;

ANALYZE candidates;
ANALYZE candidate_skills;

-- Free-text "contains" search: expect "Bitmap Index Scan on idx_candidates_search_trgm".
EXPLAIN ANALYZE
SELECT id FROM candidates
WHERE deleted_at IS NULL AND search_text LIKE '%user12345@%' ESCAPE '\';

-- Has ALL of (java, go) + status, newest first, first page: expect index scans only.
EXPLAIN ANALYZE
SELECT c.id FROM candidates c
WHERE c.deleted_at IS NULL
  AND c.status IN ('SCREENING')
  AND EXISTS (SELECT 1 FROM candidate_skills k WHERE k.candidate_id = c.id AND k.skill = 'java')
  AND EXISTS (SELECT 1 FROM candidate_skills k WHERE k.candidate_id = c.id AND k.skill = 'go')
ORDER BY c.created_at DESC, c.id DESC
LIMIT 20;
