# CI/CD and DevOps learning feature plan

Teach developers how to read, author, debug, and verify real-world CI/CD pipelines—grounded in production workflows like GitHub Actions, Maven/npm build lifecycles, Docker service containers, and automated deployment gates.

## Feature goals

- Move beyond passive YAML reading: let learners write workflow files, configure triggers/runners/caches, wire ephemeral test databases, and diagnose broken pipelines.
- Distinguish **CI (Continuous Integration)** quality gates from **CD (Continuous Delivery/Deployment)** release stages.
- Integrate with existing Z365 sections (`/learn`, `/questions`, `/labs`) and feed verified completions into the developer profile once backend-verified grading is enabled.

## Curriculum pillars

1. **Workflow anatomy & triggers:** `on` events (`push`, `pull_request`, path filters, release tags), jobs, `runs-on` runners, and job dependency graphs (`needs`).
2. **Build tools & caching:** Maven wrapper (`./mvnw clean verify` vs. `test`/`package`), npm workspaces (`npm ci`, typecheck, build), and dependency caching (`~/.m2`, npm cache).
3. **Service containers & integration testing:** Running ephemeral databases (e.g., `postgres:18-alpine`) with health checks (`pg_isready`), environment variable injection, Flyway migrations, and Testcontainers.
4. **Debugging broken pipelines:** Hands-on labs fixing real failure modes—missing `chmod +x` permissions, wrong Java/Node versions, flaky health checks, leaked secrets, or skipped verification gates.
5. **From CI to CD:** Artifact publishing, container image builds, registry pushes, environment approvals, and staged rollouts (staging to production).

## Reference workflows in this repository

Use Z365's own workflows as living case studies inside lessons and comprehension questions:

- `.github/workflows/backend-ci.yml` — Java 21, Maven wrapper, Maven caching, PostgreSQL 18 service container, and `./mvnw clean verify`.
- `.github/workflows/frontend-ci.yml` — Node.js workspace installation, typechecking, tests, and Vite production build.
- `.github/workflows/runner-ci.yml` — Isolated runner verification workflow.

## Phased delivery

1. **Phase 1 — Learning path & comprehension:**
   - [x] Add the **CI/CD pipelines in practice** learning path to `/learn` (`apps/web/src/lib/data.ts`).
   - [ ] Author CI/CD comprehension questions in Question Studio (`COMPREHENSION` category) covering workflow triggers, caching, Maven lifecycles, and CI vs. CD boundaries.
2. **Phase 2 — Guided workflow authoring & deterministic validation:**
   - [ ] Add an interactive YAML editor exercise in `apps/web` backed by deterministic backend validation in `apps/core-api` (`questions` / `learning` modules).
   - [ ] Validate learner-authored GitHub Actions YAML against schema rules and scenario assertions (required triggers, pinned runtime versions, health checks, no hardcoded production secrets, proper `needs` ordering) without requiring untrusted container execution.
3. **Phase 3 — Broken-pipeline debugging labs & CD simulations:**
   - [ ] Add CI/CD debugging scenarios to `/labs` where learners inspect realistic build logs (failed migrations, permission errors, bad env vars) and patch the workflow file.
   - [ ] Record verified completions into Z365 activity and the DevOps/CI-CD skill dimension on the developer profile.

## Core API ownership

Keep CI/CD curriculum metadata, workflow-rule evaluation, and progress tracking inside `apps/core-api` (`learning` and `questions` modules). Static YAML schema and rule grading runs deterministically in Java; live container-based pipeline execution stays gated behind the isolated runner design in [coding-environment.md](coding-environment.md).
