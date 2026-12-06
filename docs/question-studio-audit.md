# Question Studio audit and implementation boundary

Audit date: 2026-11-07.

The core API is Spring Boot 4 / Java 21 with PostgreSQL and Flyway V1–V5. Account authentication already uses session cookies, CSRF-protected writes and a single users.role authority. The fallback stateless security chain must not receive the new question APIs. Existing challenge records are mutable and are not suitable as reproducible grading snapshots. Their response DTO excludes solution_template. Profile and platform APIs remain separate.

The React app uses Vite, TanStack Query, Axios, Zod and shared Light/Focus glass tokens. Existing resource checklists are explicitly illustrative; they are not submissions and must not be reused as grading. The Home changes were already uncommitted when this work began and are retained.

The runner directory contained an empty worker and no execution service. The available local Docker daemon has runc only, not gVisor. No untrusted code may fall back to that runtime or to host processes. Code question validation and submission must be unavailable until a separately configured gVisor runner has qualified its pinned language images.

Implementation order: deterministic COMPREHENSION authoring/validation/independent review/publication/submission, immutable snapshots and RBAC; CODING and DEBUGGING through the authenticated isolated runner contract; TESTING and ENGINEERING remain blocked strategies until their execution and assessment contracts pass qualification. AI drafting is optional and must never bypass validation or independent approval. No external AI provider is enabled by default.

The new model lives alongside legacy challenges rather than mutating historical challenge data. Public DTOs are constructed explicitly and exclude accepted answers, reference programs, hidden tests, validation fixtures and execution credentials. Audit entries contain identifiers and transitions, never source code, answers or secrets.
