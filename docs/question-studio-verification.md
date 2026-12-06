# Question Studio verification — 2026-11-07

The existing backend, frontend, authentication and runner scaffold were audited before implementation. Existing Home work and the profile design were preserved.

## Executed checks

- Maven: 33 tests, 32 passed and one existing Docker/Testcontainers opt-in test skipped. Native PostgreSQL session tests ran against a separately created disposable database, including real Flyway V1–V7, registration/login/CSRF, separate author/reviewer/learner accounts, version publication and persisted grading.
- All 40 built-in drafts passed schema, distinct fingerprint, reference-answer and intended-failure checks. PostgreSQL import created 40 pending-review versions and no automatic publications. A synthetic reviewer published and verified one fixture only in the disposable test database.
- Frontend: 6 calendar tests and 67 Vitest tests passed; strict TypeScript and production Vite builds passed. npm audit reported zero vulnerabilities. Monaco remains a separate lazy-loaded asset; Vite reports a large-chunk warning.
- Runner: 8 policy/authentication/framing/cleanup tests passed. The real gVisor qualification test was explicitly skipped because this workstation has no runsc. No submitted program was executed on the host or through runc.
- Browser: real Monaco editing, optimistic draft save, fork, reference validation and request-review succeeded. The learner submitted an actual answer through the API and received a persisted ACCEPTED result with 100/100 and the reviewed explanation.
- Official and Verified filters returned the expected server results. A ROLE_USER account could create a community draft but had no official-curation or review controls. Light and Focus-based Dark modes were inspected. Solver and Studio layouts were checked at 390 × 844 with one-column content and no horizontal overflow.
- A late JSON-adapter initialization error was reproduced in an isolated temporary Monaco harness. Registering standalone feature services before language initialization fixed the missing-service errors. JavaScript/JSON switching and editor remounts then produced no new browser errors. The harness was removed.

## Local state and limits

The tested API artifact was rebuilt and the existing workspace API on port 8082 restarted with RUNNER_ENABLED=false. The normal Vite proxy on port 5173 successfully returned the new question catalog. No account was promoted, and no unreviewed starter question was published in the user's application database. A curator must import the collection and a different reviewer must approve each question.

Temporary QA tabs, the API on 8084, Vite on 4174 and the dedicated test database were removed. The user's normal frontend, persistent database and unrelated services were retained. Screenshots of the Studio, explorer and backend-evaluated result were saved as local task artifacts.

COMPREHENSION is the complete graded milestone. CODING and DEBUGGING strategies are implemented but live execution remains disabled at the user's request; their isolation qualification is not certified here. TESTING and ENGINEERING publication stays blocked until reliable execution and assessment contracts exist. Optional provider-based AI drafting is off unless explicitly configured; AI provenance never bypasses validation or independent approval.
