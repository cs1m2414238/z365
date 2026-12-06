# Z365 Question Studio and evaluation

## Scope and current milestone

COMPREHENSION is implemented end to end: authoring, draft saves, reference validation, intended wrong-answer validation, independent review, publication, filtering, submission, backend grading, explanations, immutable results, archive access and admin replay.

CODING and DEBUGGING have separate backend strategies and a private isolated-runner protocol. Python is the first execution target. They cannot validate, publish or receive grades until a dedicated Linux gVisor runner qualifies its immutable image. This workstation's Docker runtime lacks runsc; live sandbox qualification was not claimed. TESTING and ENGINEERING drafts are supported, but their publication is deliberately blocked until mutation-testing and engineering-assessment contracts are qualified. They never return placeholder scores.

Legacy challenge and frontend resource-preview pages remain separate from evaluated questions. No reference solution or seeded grading response is bundled into learner code.

## Versioning and lifecycle

Flyway V6 creates studio_questions, question_versions, question_submissions and question_audit. V7 adds source, public attribution, per-version verification/AI provenance, duplicate fingerprints and the official collection import ledger.

A question has stable identity and a pointer to its current published version. Every version has a monotonic number, optimistic revision, immutable-on-publication definition, SHA-256 content fingerprint, validation report and pinned evaluator version. Forking creates a new DRAFT; it does not update the published snapshot. Older submissions reference their original version. Archived questions reject new submissions while historical results remain readable by their owner.

Transitions:
- DRAFT → VALIDATING → VALIDATED on successful reference and negative-fixture checks.
- Failed or interrupted validation returns to DRAFT without a valid approval.
- VALIDATED → IN_REVIEW by the author.
- An independent REVIEWER or ADMIN may publish or return the version to draft, with a review note.
- PUBLISHED versions cannot be edited. Authors can fork and archive their own versions; admins can archive any version.
- A published pointer cannot be moved backward to an older version.
- Validation and evaluation leases that exceed five minutes are recovered without assigning a grade.

Saving invalidates prior validation. Optimistic revisions reject stale saves and publishing actions. AI-assisted provenance does not change any gate.

## Roles

Existing session authentication and CSRF are reused. Every authenticated developer can author COMMUNITY questions and access only their own private versions. ROLE_AUTHOR is a curator who can also create OFFICIAL drafts and import the official collection. ROLE_REVIEWER and ROLE_ADMIN can inspect contributions for review and curate official drafts. Nobody may approve or verify a question they authored. Only admins may replay stored submissions. Public attribution snapshots the author's username, never their email.

No registration or public endpoint accepts a role or grants staff privileges. Provision two separate existing accounts through the operator-only helper:
    
    pwsh -File scripts/grant-question-role.ps1 -Username your_author -Role AUTHOR
    pwsh -File scripts/grant-question-role.ps1 -Username your_reviewer -Role REVIEWER

Run only against the intended database container. Grants are audited. Sign out and sign back in after a role change; revoke active sessions when reducing roles. Do not auto-promote the first public registration.

## REST inventory

All endpoints are under /api/v1 and return the normal success envelope. Writes require the session CSRF token.

- GET /questions?type=&difficulty=&source=&verified=&query=&topic=&page=&size= — published catalog. source accepts OFFICIAL, COMMUNITY or AI_ASSISTED; verified=true requires the stronger badge.
- GET /questions/{questionId} — current learner projection.
- POST /questions/{questionId}/submissions — authenticated, with Idempotency-Key; includes versionId, answers, source and language.
- POST /questions/{questionId}/sample-runs — authenticated. Runs one selected public example with the published version's pinned runner. Returns the runner verdict and stdout without creating a submission.
- GET /question-submissions — own history.
- GET /question-submissions/{id} — own stored result and original public question snapshot; admins may also inspect.
- GET /studio/access — current role capabilities and optional drafting availability.
- GET/POST /studio/questions — own private versions / create community draft. Curators may use POST ?source=OFFICIAL. Clients cannot grant themselves curator status.
- GET/PATCH /studio/versions/{id} — private author definition / optimistic draft save.
- POST /studio/versions/{id}/fork — new version of the author's question.
- POST /studio/versions/{id}/validate — real validation pipeline.
- POST /studio/versions/{id}/actions/{action} — request-review, publish, reject, verify, archive, recover-validation.
- GET /studio/versions/{id}/audit — staff audit trail.
- POST /studio/submissions/{id}/replay — admin replay with original answer, snapshot, evaluator and pinned execution context; original result is retained.
- POST /studio/ai-drafts — optional configured provider; returns only an AI-marked DRAFT.
- POST /studio/official-collection/import — curator-only, idempotent built-in import; validates 40 drafts and queues them for review, publishing none.
- POST /studio/coding-starter/import — curator-only, idempotent import of three beginner Python drafts. In Studio, validate each draft with a qualified runner and request independent review before publication.

Question content is plain text/code, not trusted HTML. The Monaco editor and workers are hosted locally. Private author definitions are never used as learner DTOs. Learner results exclude accepted terms, correct choice IDs as answer keys, reference programs, hidden test IDs/inputs/expected outputs, candidate diagnostics from hidden runs, negative programs and service credentials. Public examples are explicitly selected by the author. Learner explanations are separately authored and reviewed; never paste a private answer key into that field.

## COMPREHENSION grading

Official and Community questions share the same database, immutable snapshots, solver UI and evaluators. Source is assigned when a stable question is created. AI-assisted is separate provenance: an official or community contribution can be AI-assisted, and the flag cannot be removed later. The AI-assisted explorer filter intentionally overlaps the two origin filters.

The private backend resource questions/comprehension-foundations-v1.json contains 40 AI-assisted COMPREHENSION drafts spanning DSA, Java/JavaScript/Python, React, Spring Boot, Express, FastAPI, debugging, testing, HTTP and database reasoning. Each includes two prompts, reference keys, two distinct intended mistakes and a learner explanation. They assess reasoning rather than sandboxed code execution. The collection test validates every definition, fingerprint and answer/failure fixture. Import is explicit, transactional and one-time per database; it creates no users or simulated reviewer approvals. An independent reviewer must inspect each version, its difficulty and explanations, then approve publication in Studio. Until approved, drafts stay out of the public bank.

The validation bot checks structure, allowed metadata, exact duplicate fingerprints, reference answers/programs and expected failure verdicts. Its report counts prompts, execution tests, hidden cases and negative fixtures. It does not infer conceptual correctness, difficulty or complete coverage; those require review. Code case and indentation are preserved in duplicate fingerprints. Semantic/paraphrased duplicate detection is not implemented.

After publication, an independent reviewer may award Verified with a note of at least 30 characters documenting difficulty, edge cases and coverage. The gate requires matching passed validation, an explanation of at least 80 characters, two distinct intended failures, and either two comprehension prompts or four execution tests including two hidden cases. The badge belongs to that version; a fork starts unverified. Publication alone never awards it.

SINGLE_CHOICE compares one selected choice ID. MULTI_CHOICE compares exact sets and rejects duplicates. SHORT_TEXT compares one answer against explicit accepted alternatives after Unicode NFKC normalization, trimming, whitespace collapse and case folding. This is deterministic exact-term assessment, not semantic essay grading. The learner UI states that rule.

Weights are positive integers; score is floor(100 × earned / possible). No browser calculation determines the grade. The validation pipeline must accept the complete reference answer and reject at least one structurally valid intended wrong answer. Explanations are returned only with an evaluated result, not the private answer key.

## Coding and debugging grading

Programs read stdin and write stdout. The API retains expected outputs and compares them outside the sandbox using CRLF normalization and trailing-whitespace removal (stdout-v1). Every allowed language must have a passing reference solution; all tests are run. At least one hidden case and one intended failing program are mandatory. Every failure fixture declares its expected verdict, such as WRONG_ANSWER, RUNTIME_ERROR or TIME_LIMIT; validation checks that exact verdict. DEBUGGING additionally rejects a starter that already passes all checks.

The runner receives only a candidate program and one input, never expected outputs or evaluator secrets. During validation the reference program itself is the candidate and uses the same isolation policy. Hidden stdout/stderr is never returned to learners. Infrastructure failures yield ERROR with no score, rather than WRONG_ANSWER or fabricated acceptance. Validation work has a 60-second declared execution budget. Runner admission, source/input/output lengths, wall time, memory, CPU, PID count and cleanup are bounded.

The saved validation context pins protocol, runtime, qualification fingerprint and language image IDs. Preserve old image IDs, input snapshots and v1 evaluator implementations for reproducibility. If a pinned runtime/evaluator is unavailable, fail closed; do not silently regrade with a different environment. Admin replay compares a fresh evaluation with the stored result and audits any drift without overwriting history.

## Optional AI drafting

Disabled unless QUESTION_AI_URL (complete Chat Completions endpoint), QUESTION_AI_KEY and QUESTION_AI_MODEL are configured on the server. Use HTTPS for a remote provider. No default model or external service is selected. Only an author's explicit brief and the generic draft schema are sent; existing private questions, answer keys and service secrets are not added to the prompt. The UI explains that transfer before generation.

Provider JSON is size-bounded, parsed and bean-validated. The endpoint forces aiAssisted=true and DRAFT status. It has no publication or approval capability. Provider failures produce errors, not canned drafts. No live provider request is made in tests; the transport test uses a local disposable HTTP server. JSON mode is not treated as schema validation: https://developers.openai.com/api/docs/guides/structured-outputs

## Verification and deployment

Run the existing Maven suite, frontend tests/typecheck/build, and runner tests. Backend QuestionWorkflowTest runs the complete deterministic workflow against a real database engine (H2 in the default suite); the native PostgreSQL suite also exercises Flyway V1–V7, session authentication, the 40-draft import, source filters and independent Verified review.

    cd apps/core-api
    ./mvnw test
    cd ../..
    npm test
    npm run typecheck
    npm run build
    python -m pytest apps/runner/tests

See apps/runner/README.md for the separate gVisor host, image qualification and opt-in adversarial suite. RUNNER_ENABLED defaults to false. Leave it false on this workstation as requested. After dedicated-host qualification, an operator must explicitly enable it in addition to configuring the URL and token. Do not point the runner at an application host or mount its daemon socket into a submitted-code container.

Important deployment controls: private runner networking with TLS or a trusted loopback/tunnel, private service token, database backups and least-privilege application credentials, request-size limits at ingress, staff account provisioning, and retention of historical execution images. Restrict direct database writes and audit-table mutation to operators; ordinary Studio routes have no audit update/delete API. Audit records omit source code, answers and tokens.
