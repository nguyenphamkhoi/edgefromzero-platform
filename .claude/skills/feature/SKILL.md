---
name: feature
description: Implement one EdgeFromZero platform feature on its own branch, outside a /build-phase run (a later feature, a fix of a Blocked one) - spec check, branch, implementation plan for approval, code, verification, document updates, report. Does not commit.
argument-hint: <FEATURE-ID>
disable-model-invocation: true
---

# Implement feature: $ARGUMENTS

The argument is the feature ID (for example `FRM-07`). Phases are built by `/build-phase`; this skill builds **one** feature
on its own: a feature marked later in `docs/FEATURES.md`, a `Blocked` feature, or a feature the user wants built with an
approval stop. Work in the edgefromzero-platform repository (the folder that contains `docs/FEATURES.md`). Documents are in
English; talk to the user in the language they use. Follow `docs/CODING_RULES.md` throughout.

## 0. Find the spec and check it is ready

1. Find `docs/features/*/<FEATURE-ID>-*.md`. If there is none, write it now from the lite spec template
   (`docs/features/README.md` §7.3) into `docs/features/later/` (create the folder), from the feature's row in
   `docs/FEATURES.md`.
2. Read the spec, its phase plan if it has one, and `docs/features/README.md`.
3. Check, and stop to ask the user if any check fails: every feature it depends on is `Done`; nothing it needs waits on the
   user in `docs/WAITING_ON_USER.md` without a fake adapter.
4. **Resume.** If the status is `In progress` and the spec has an approved `## 8. Implementation plan`, compare it with the
   branch (`git status`, `git diff main...HEAD`) and continue where the work stopped. If the status is `In review` or `Done`,
   say so and ask.

## 1. Branch

- The working tree must be clean (`git status --short`). If it is not, show the changes and ask.
- Branch `feat/<FEATURE-ID>-<kebab-case-name>` (a `Blocked` feature of phase n: `fix/phase-<n>/<FEATURE-ID>-<name>`). If it
  exists, switch to it. Otherwise: `git switch main`, `git pull --ff-only origin main`, `git switch -c <branch>`.

## 2. Implementation plan, then STOP

Read the ARCHITECTURE sections and DATABASE tables the spec names and the code you will change or extend (follow the patterns
already in the code; do not invent parallel ones). Then add `## 8. Implementation plan` to the spec:

- The acceptance criteria you will satisfy.
- Files to create or change, in the order migration → domain → application → api → events → tests → frontend, one line each.
- The migration file name (`V<yyyyMMddHHmm>__<description>.sql` in `db/migration/<module>/`), its tables, constraints and
  indexes (DATABASE.md §2).
- Events published and subscribed to, with their ARCHITECTURE §6.4 rows.
- The test list (CODING_RULES → Testing rules), each test with its **seam** (aggregate method, application service,
  endpoint, subscriber, component). Once approved, the `tdd` skill tests only there.
- New business terms, and the documents to update.
- Anything in the documents or the code that looks wrong or ambiguous.

Show the plan and **stop. No code until the user approves.** The user may first have it checked with
`/review-feature <FEATURE-ID> plan`.

## 3. Implement

1. Set the status `In progress` (spec, and the phase plan's order table if there is one).
2. Implement in the planned order, with the rules of CODING_RULES: module boundaries, outbox for every event, idempotent
   subscribers, permission and data-level checks, `BusinessException` with an `ErrorCode`, never editing an applied
   migration, no secrets or URLs in code, ports with fake adapters for anything that needs an account.
3. Domain and application logic **test-first** with the `tdd` skill. New business terms through the `domain-modeling` skill.
4. A deviation from the approved plan or a document: stop and ask first; record agreed deviations in section 8.

## 4. Verify

Run and report the real commands and results:

- `(cd backend && ./mvnw clean verify -Dmodule=<module>)` per module changed, and
  `(cd backend && ./mvnw spotless:apply && ./mvnw spotless:check)`. A change in `common/` or `pom.xml`:
  `(cd backend && ./mvnw clean verify)`.
- An API change with a frontend part: `sh scripts/gen-api.sh` before the frontend.
- Frontend: in `frontend/`, `corepack pnpm format:check`, `lint`, `typecheck`, `test`, `build`.
- Endpoints: start the local stack (`docs/LOCAL_DEVELOPMENT.md`), call each endpoint for the success case and at least one
  error case, check the rows (`docker compose -f deploy/compose.yml exec -T postgres psql -U platform -d platform -c '…'`).
- Stop every process you started.

A failure whose cause is not obvious: the `diagnosing-bugs` skill. Never report a check you did not run.

## 5. Documents and report

1. Update in the same change: `docs/DATABASE.md`, ARCHITECTURE §6.4 for events, a new ADR for a new decision (and the ADR
   table of `docs/README.md`), `docs/LOCAL_DEVELOPMENT.md` and `deploy/prod/.env.example` for new variables,
   `docs/WAITING_ON_USER.md` for anything that waits on the user, `docs/FEATURES.md` (status of the feature).
2. Fill **section 7, Result**: files changed in summary, migration, events, commands run with results, deviations,
   follow-ups. Set the status `In review`.
3. Tell the user what was built, the checks and their results, the documents updated and open items. Do **not** commit: next
   is `/review-feature <FEATURE-ID>`, then `/ship-feature <FEATURE-ID>` (or `/ship-feature` alone, which also reviews).
