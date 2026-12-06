---
name: close-phase
description: Close one EdgeFromZero platform phase - check every feature is Done, run the full checks and the end-to-end flow on the local stack, bring every document up to date with the code, run a retrospective, and write the closing report and carry-overs. Called by /build-phase; commits only when the user asks.
argument-hint: <phase-number>
disable-model-invocation: true
---

# Close phase $ARGUMENTS

This is step 4 of the process in `docs/features/README.md`. Work in the edgefromzero-platform repository: the folder that
contains `docs/FEATURES.md`. Documents are in English; talk to the user in the language they use. Report only checks you
actually ran, with their real results; a check that cannot run on this machine (a missing tool) is reported as not run,
with the reason, and added to `docs/WAITING_ON_USER.md`.

The goal: prove the phase works, and leave documents that match the code. This project writes no learning documents, build
guides or course material.

## 0. Starting point

1. Read `docs/features/README.md`, `docs/features/phase-$ARGUMENTS/README.md`, every spec in that folder (their Results),
   and the Phase $ARGUMENTS section of `docs/FEATURES.md`.
2. List every feature that is not `Done` (with its status). Called from `/build-phase`, they are carried over (§5).
   Called by the user directly, ask whether to finish them first or carry them over.
3. Called by the user directly: switch to `main`, `git pull --ff-only origin main`, clean working tree, and create
   `chore/phase-$ARGUMENTS/close`. Called from `/build-phase`: stay on the phase branch.

## 1. Full checks

Run from the repository root and record each command with its result:

- `(cd backend && ./mvnw clean verify)` (every test, ArchUnit boundaries, JaCoCo) and `(cd backend && ./mvnw spotless:check)`.
- In `frontend/`: `corepack pnpm install --frozen-lockfile`, then `format:check`, `lint`, `typecheck`, `test`, `build` (the
  build also runs the bundle check: a guest page loads no admin or journal chunk).
- `docker compose -f deploy/compose.yml --profile app up -d --build --wait`, then `docker compose -f deploy/compose.yml ps`:
  every container healthy.

## 2. Acceptance and end-to-end check

1. Run the **end-to-end check** of the phase plan (§6) step by step against the local stack (`curl` on the app's port,
   `docs/LOCAL_DEVELOPMENT.md`), and check the database rows and events it should produce
   (`docker compose -f deploy/compose.yml exec -T postgres psql -U platform -d platform -c '…'`). For flows with a user
   interface, start `corepack pnpm dev` in `frontend/`, check that the pages load and call the API through the proxy, and
   list the UI steps the user should click through.
2. Go through the acceptance criteria of every spec and the phase's goal in `FEATURES.md`; mark each as met, with the
   evidence (test name, command, response).
3. Stop every process you started and confirm the ports are free.

A failure: fix it when the fix is small and inside the phase's scope (and verify again), otherwise record it as an open item
(§5).

## 3. Deployment check (phases with a deployment change)

If the phase changed `deploy/`, `.github/workflows/` or the Docker images: run the production compose file locally with
`DOMAIN=localhost` as `docs/DEPLOYMENT.md` describes, and record `docker stats --no-stream` (memory per container against the
4 GB budget). Never run the deploy job, touch the VPS or Cloudflare from here: those steps belong to the user
(`docs/WAITING_ON_USER.md`).

## 4. Bring every document up to date with the code

Update, do not only check. Read each document against the code of the phase and fix whatever is missing, outdated or
contradicts the code. List every change for the report.

| Document | Bring up to date |
|---|---|
| `docs/ARCHITECTURE.md` | Every section the phase touched: §2 stack and versions, §3 modules and the schemas they own, §4 layout, §5 package structure, §6.4 event catalog (every event the code publishes or subscribes to), §7 auth, §8 frontend, §9 files, §10 deployment, §11 scheduled jobs, §12 cost. Every decision of the phase has an ADR linked from the right section |
| `docs/DATABASE.md` | Every table, column, constraint and index the phase's migrations created; "draft" sections of the phase's schemas become "built" |
| `docs/LOCAL_DEVELOPMENT.md` | Every new environment variable, port, Compose service, command, seed account or tool |
| `docs/DEPLOYMENT.md` | Every new variable, volume, job, backup or runbook step the phase added |
| `docs/CODING_RULES.md` | Conventions the phase introduced in practice |
| `docs/FEATURES.md` | Tick the phase's features; scope changes recorded as decisions, not silently |
| `docs/adr/` | Decisions taken during the phase that have no ADR yet |
| `docs/GLOSSARY.md` | Every business term the phase's code, specs and UI use is defined once, in the right module section (`domain-modeling` skill) |
| `docs/WAITING_ON_USER.md` | Rows the phase added; rows it resolved marked done |
| `docs/README.md` | New documents listed, ADR table complete |

Useful searches: event types in the code against §6.4; `db/migration` files against DATABASE.md; `${…}` placeholders in
`application.yml` against LOCAL_DEVELOPMENT.md and `deploy/prod/.env.example`; `@PreAuthorize` checks against ARCHITECTURE §7.

## 5. Retrospective, closing report and carry-overs

1. **Retrospective.** Run the `retro` skill over the phase (sources: section 7 of every spec, the review findings, the phase
   plan's §4 and §10, this session). Each proposal becomes an open item with the concrete change.
2. Fill §9 **Closing report** of the phase plan: checks run and results (and the ones that could not run), the end-to-end
   result, acceptance status, documents updated, open items. Each open item carries a proposal; they become §8 "Carried
   over" of the next phase's plan.
3. Set the phase status to `Done` in the phase plan, in the phase table of `docs/features/README.md` and in the phase
   overview table of `docs/FEATURES.md`.

## 6. Report and stop

Tell the user: what was checked and the results, the acceptance status, every document updated and why, the retrospective's
proposals, the new rows of `docs/WAITING_ON_USER.md`, and the carried-over items.

**Do not commit until the user asks** (`/build-phase` commits itself). When they ask: check the staged diff (outside
`.claude/` and `CLAUDE.md`) and the message for the no-trace words, secrets and `.env`, commit on
`chore/phase-$ARGUMENTS/close` with `docs: close phase $ARGUMENTS`, push, merge into `main` with `--no-ff`, push `main`.
