---
name: build-phase
description: Build a whole EdgeFromZero platform phase in one run (lite mode) - write the phase plan and short specs with every decision taken, build each feature slice with its own fresh sub-agent on one phase branch, close the phase, and merge into main and push when every check is green.
argument-hint: <phase-number>
disable-model-invocation: true
---

# Build phase $ARGUMENTS (lite mode)

You build **Phase $ARGUMENTS** from plan to merge in one run, as lite mode in `docs/features/README.md` §7 describes. Every
phase of this project runs in lite mode. You are the **orchestrator**: you plan, hand each slice to a sub-agent, commit, and
close. The sub-agents read and write the code, so your own context stays free for coordination across the whole phase.

Work in the edgefromzero-platform repository (the folder that contains `docs/FEATURES.md`), shell commands from its root.
Documents and commit messages are in English; talk to the user in the language they use. The run goes through without
questions: take every decision yourself and record it. Stop only where this file says **stop**.

## 0. Starting point

1. Read `CLAUDE.md`, `docs/features/README.md` (the process, §7 lite mode, the templates), `docs/CODING_RULES.md`,
   `docs/WAITING_ON_USER.md` and the Phase $ARGUMENTS section of `docs/FEATURES.md`. If no phase number was given, take the
   first phase of the phase overview table that is not `Done` and say which one.
2. **Resume.** The phase may have started on another machine: run `git fetch origin` first. If the branch
   `feat/phase-$ARGUMENTS/build` exists locally or on `origin`, switch to it (`git switch feat/phase-$ARGUMENTS/build`
   tracks the remote one) and `git pull --ff-only`; the phase plan lives on that branch, not on `main`. Then continue at
   the first step not finished: **first** re-verify the features marked `Done (unverified: …)` when the missing tool is now
   present (§2.5); planning committed → §2 from the first feature that is neither `Done` nor `Blocked`
   (uncommitted changes on the branch belong to that feature: dispatch a **new** sub-agent for the unfinished slice and tell
   it to continue from them; never resume an old sub-agent with SendMessage, §2) → §3. In a new session read only the plan's
   order table, §10 Orchestrator notes and `git log --oneline main..HEAD`; do not re-read the specs of features that are
   `Done`.
3. **Stop** and ask only when: the previous phase is not `Done` in the phase overview table of `docs/FEATURES.md`; the
   working tree is not clean (outside a resume); `.claude/setup-local.sh check` fails (the git hooks are not installed).
   Anything else that is missing (an account, a secret, a paid service, a tool such as Docker) does **not** stop the run:
   see §1, decisions.
4. Otherwise: `git switch main`, `git pull --ff-only origin main` (skip the pull when `origin` does not exist yet, and say
   so in the report), `git switch -c feat/phase-$ARGUMENTS/build`.

## 1. Plan

Read `.claude/skills/plan-phase/SKILL.md` and follow its §1–§3, with these lite overrides:

- Phase plan: header row `| Mode | Lite ([features/README.md](../README.md) §7) |`; status `In progress`; the Branch column of
  the order table is `feat/phase-$ARGUMENTS/build` for every feature. Specs follow the **lite spec template** (README §7.3).
- **Decisions:** take your recommended option for each and fill the Decision column with a one-line reason. A decision that
  adds a library or infrastructure or changes the architecture gets an ADR (`docs/adr/README.md`) and a row in the ADR table
  of `docs/README.md`. A new library or outside service that is not in the stack of `docs/ARCHITECTURE.md` §2 is **not**
  added: take the option that needs none, record it, and add the library as a question to `docs/WAITING_ON_USER.md`.
- **Money, accounts, secrets.** A choice that needs the user's money, an outside account or a secret takes the option that
  runs locally without it: a port (interface) with a fake or local adapter, the real adapter switched on by configuration
  later. Record it in the plan's §5 and add one row to `docs/WAITING_ON_USER.md` (what, why, which feature, what to do).
- Business terms go into `docs/GLOSSARY.md` with the `domain-modeling` skill.
- Add the last section `## 10. Orchestrator notes` to the phase plan, with the three headings **Standing constraints**,
  **Open follow-ups** and **Log**. It is what a new session reads to continue (§0.2), so everything the run must remember
  goes there and not only into the conversation.
- Set the phase's status to `In progress` in the phase overview table of `docs/FEATURES.md`.

Then commit with the **commit procedure** (§5): `docs: plan phase $ARGUMENTS`.

## 2. Features, one sub-agent per slice

For each feature of the order table, in order, that is not `Done` (in waves when the plan lists them, step 6):

1. If a feature it depends on is `Blocked`, set it `Blocked` too (reason: the dependency) and go to the next one.
2. **Cut the feature into slices before dispatching.** A sub-agent whose context grows past about 200k tokens becomes slow
   and costly (every turn re-reads all of it). Cut by layer, one fresh sub-agent per slice, in this order:
   - **A.** backend of one module: migration → domain → application → api → events → its tests; when a frontend slice
     follows, its last step is `sh scripts/gen-api.sh` (no running stack needed), which regenerates
     `frontend/src/shared/types/api.ts`;
   - **B.** a subscriber or other change in a second module (its own migration, its tests);
   - **C.** frontend (route, pages, components, tests); its `types.ts` aliases the generated types from the start and writes
     no response type by hand.

   A feature that needs only one slice (small, one module, no frontend) stays one agent. Give each slice the **feature
   prompt** below with its scope added ("Slice A of A–C: backend of the forum module only; do not start B or C") and what
   the earlier slices left (files, endpoints, event types). Run the slices of a feature one after another, never in
   parallel (in a wave, step 6 says how many features build at once). Every slice runs only its own checks: the module
   check (`-Dmodule=<module>`, CODING_RULES → Commands) and `spotless:check` for A and B, the frontend commands for C; the spec's Result is written by the last slice from the
   earlier reports. A slice never runs the whole `./mvnw clean verify`: that runs once per phase, in the close (§3).
3. **A sub-agent is never resumed.** If one stops early (rate limit, error, timeout) or you need a correction, dispatch a new
   sub-agent for the unfinished part with a fresh context: the feature prompt, the slice, and "Continue from the uncommitted
   changes in the working tree (`git status --short`, `git diff`)". Do not use SendMessage to wake an old sub-agent.
4. Read each slice report, and after the last slice check it yourself: `git status --short` shows the feature's changes, and
   the report lists the module check and `spotless:check` (or the frontend commands) as green.
   - **Green:** set the status `Done` in the spec and the order table, append to the plan's §10 (a Log line with the
     commit, new open follow-ups, new constraints; remove follow-ups the feature closed), then commit with the commit
     procedure: `feat(<scope>): <FEATURE-ID> <summary>` and body lines `- <main change>`,
     `- Migration: … / Events: … / Tests: …`.
   - **Red:** dispatch one fix sub-agent with the failing command and the report (it uses the `diagnosing-bugs` skill).
     Still red: `git stash push -u -m "<FEATURE-ID> wip"`, set the status `Blocked` with the reason and the stash name in
     the spec's Result, commit the status change, and go on.
   - **Red because a tool is missing on this machine** (no Docker for Testcontainers, no tesseract): the code and its unit
     tests stay; the slice records which checks could not run. Commit the feature as `Done (unverified: <check>)` in the
     order table, list the exact commands to run later in the plan's §10 Open follow-ups, and go on. Integration tests are
     still written: they only cannot run here.
   - After every commit, `git push -u origin feat/phase-$ARGUMENTS/build`, so the run can continue on another machine.
   - **Read CI after every push**, on every machine, before the next dispatch or merge: `gh run list --branch
     feat/phase-$ARGUMENTS/build --limit 1` (wait while it runs), and when it is red `gh run view <id> --log-failed`. Red →
     one fix sub-agent with the failing job's log first, its commit pushed and its run read again; only then the next
     feature. A full-suite failure that no module check shows (shared database, connection pools, rate limits) is found
     here, not at the close. Without `gh` or a remote, say so in the §10 Log line and go on.
5. **Re-verify** (at a resume, on a machine that has the missing tool): for each `Done (unverified: …)` feature, in order,
   dispatch one fresh sub-agent with the feature prompt, "the code is committed; run only its checks and fix what fails",
   and the commands from §10. Green: status `Done`, commit `fix(<scope>): <FEATURE-ID> verified …` (or
   `docs: <FEATURE-ID> verified` when nothing changed but the status), push. Red: the usual red path above.

6. **Parallel waves** (when the phase plan's §2 lists waves; otherwise build in order as above). A wave's features start
   together, at most 5, each in its own worktree: `git worktree add .worktrees/<ID> -b feat/<ID>-<name>
   feat/phase-$ARGUMENTS/build` (the branch from the current phase branch, **never** from `main`; `.worktrees/` excluded
   through `.git/info/exclude`; the branch is never pushed). In each worktree fresh sub-agents build the slices one after
   another, with the feature prompt and the worktree's absolute path as the repository; a worker never commits. Each
   feature has its own migration prefix from the plan (`V<prefix>00__…`), so versions never clash and an `ALTER` sorts
   after its `CREATE`. At most three A/B slices run Maven checks at once (Testcontainers memory); C slices fill the rest.
   Workers keep out of the shared catalogs (CODING_RULES Workflow 6).
   - **Merge in the wave's listed order**, one feature at a time, on the phase branch: `git merge --squash
     feat/<ID>-<name>`; conflicts go to one integration sub-agent; then `sh scripts/gen-api.sh` (`api.ts` is regenerated,
     never merged by hand), the module checks of every module the feature touched (`-Dmodule=<m>`; `-Dmodule=app` too when
     `app` or `SecurityConfig` changed), `spotless:check`, the frontend checks. Green → one commit per feature with the
     commit procedure (`feat(<scope>): <ID> <summary>`), push, read CI (step 4). A later worktree of the same wave that
     touches the files the plan lists for the wave merges the phase branch into itself before its own merge.
   - After the merge: `git worktree remove .worktrees/<ID>` and `git branch -D feat/<ID>-<name>`. At the close no
     worktree and no `feat/<ID>-*` branch of the phase is left (`git worktree list`, `git branch --list 'feat/*'`).

**Feature prompt** (fill the `<…>`):

> You implement feature `<FEATURE-ID>` of the EdgeFromZero platform, phase `<n>`, in lite mode. Repository:
> `<absolute path>`. The branch `feat/phase-<n>/build` is checked out: stay on it and do not commit.
> `<"Resume from the uncommitted changes already in the working tree." when resuming>`
>
> Read `docs/CODING_RULES.md`, the spec `<path>`, the phase plan `<path>` (decisions in §3), `docs/features/README.md` §7,
> the ARCHITECTURE sections and DATABASE tables the spec names, and the code you extend. Follow the patterns already in the
> code (`backend/src/main/java/com/edgefromzero/common`, the other modules, `frontend/src/shared`).
>
> Build in the order migration → domain → application → api → events → tests → frontend, with every rule of CODING_RULES:
> module boundaries (another module only through its `facade`, events through the outbox, the schema of your module only),
> permissions and data-level checks, the testing rules (each endpoint: success, validation error, forbidden, not found,
> business-rule conflict; outbox and duplicate-event tests; Testcontainers, never H2). Update in the same change:
> `docs/DATABASE.md` for each migration, `docs/ARCHITECTURE.md` §6.4 for each event, `docs/LOCAL_DEVELOPMENT.md` and
> `deploy/prod/.env.example` for each new environment variable, `docs/GLOSSARY.md` for each new business term. Anything
> that needs the user's money, an account or a secret: a port with a fake or local adapter, and one row in
> `docs/WAITING_ON_USER.md`. No library or outside service outside ARCHITECTURE §2.
>
> Verify: `(cd backend && ./mvnw clean verify -Dmodule=<module>)` for each module you changed, never the whole
> `./mvnw clean verify` (the orchestrator runs it once, at the close of the phase), and
> `(cd backend && ./mvnw spotless:apply && ./mvnw spotless:check)`; an API change with a frontend part: `sh scripts/gen-api.sh`
> before the frontend, whose `types.ts` aliases the generated types; frontend changes: in `frontend/`,
> `corepack pnpm format:check`, `lint`, `typecheck`, `test`, and `build` when routes or imports changed (the bundle check
> runs with it). A failure whose cause is not obvious: use the `diagnosing-bugs` skill. A check that cannot run because a
> tool is missing on the machine: say which and why, do not fake it. Stop every process you start.
>
> Where the documents leave a choice open, take the option closest to them and record it as a deviation. Fill the spec's
> section 7 Result.
>
> Report in at most 25 lines: each command run and its result, the files changed in summary, deviations, follow-ups, and a
> commit summary line with its scope (`identity`, `content`, `forum`, `journal`, `notification`, `admin`, `platform`,
> `frontend`, `deploy`, `ci`).

## 3. Close

When every feature is `Done` or `Blocked` (none `Done (unverified)`, §2.5):

**No Docker on this machine** (`docker info` fails): do not close, the close needs the full checks. Stop here with the
branch pushed; report which features wait for verification and that `/build-phase $ARGUMENTS` continues on a machine with
Docker (it resumes, re-verifies, closes and merges).

1. **Review.** If the `code-review` skill is available, run it at `medium` on the branch against `main`. Hand the confirmed
   findings to one fix sub-agent (same verify commands), then commit `fix(<scope>): phase $ARGUMENTS review fixes`.
2. **Checks and documents, in three sub-agents** (one after another; each follows the part of
   `.claude/skills/close-phase/SKILL.md` §1–§4 named here for phase $ARGUMENTS on the current branch, no `chore/…` branch,
   no commit, and appends one Log line to the plan's §10 when it ends, so a new sub-agent can continue from there if one
   stops; never resume an old one):
   - **a. Checks:** the only run of the whole `(cd backend && ./mvnw clean verify)` (once, after the review fixes),
     `spotless:check`, the frontend checks, the deploy checks (`check-env-example.sh`, compose `config -q`). A failing
     check is fixed when the fix is small, otherwise recorded as an open item.
   - **b. End-to-end and deploy:** the end-to-end check of the plan's §6 against the local stack, Playwright, the Docker
     image build and the production compose (`docker compose -f deploy/compose.yml --profile app up -d --build --wait`,
     then `down`).
   - **c. Documents:** every spec's criteria and Result, `docs/` in sync with the code, `Blocked` features carried over,
     and the results of a and b written into a draft of the plan's §9 Closing report.
3. Run the `retro` skill over the phase yourself (sources: section 7 of every spec, the review findings, the plan's §4 and
   §10, this session) and add its proposals to the plan's §9 as open items. Set the phase `Done` in the plan, in
   `docs/features/README.md` and in the phase overview table of `docs/FEATURES.md`.
4. Commit with the commit procedure: `docs: close phase $ARGUMENTS`.
5. **Merge** when every check of step 2 is green, no feature is `Blocked` and none is `Done (unverified)` (unverified code
   never reaches `main`, because a push to `main` deploys):
   `git push -u origin feat/phase-$ARGUMENTS/build`, `git switch main`, `git pull --ff-only origin main`,
   `git merge --no-ff --no-edit feat/phase-$ARGUMENTS/build`, `git push origin main`. The push of `main` starts CI and, once
   the deploy secrets exist, the deployment to beta (`docs/DEPLOYMENT.md`). Without a remote `origin`, merge locally and say
   that the push waits on `docs/WAITING_ON_USER.md`. A feature `Blocked` or a red check: push only the branch and leave the
   merge to the user. A merge conflict: **stop** and show it.

## 4. Report

Tell the user, briefly: the decisions you took for them (the first thing they should read), each feature `Done`, `Done
(unverified)` or `Blocked` with its commit, the checks and their results, the review findings fixed, the merge and push, the
new rows of `docs/WAITING_ON_USER.md`, the retrospective's proposals and the open items.

## 5. Commit procedure

1. `git add -A`, then unstage anything unrelated to the step. Nothing secret or generated is staged: `.env`, `*.pem`,
   `*.key`, credentials, `target/`, `node_modules/`, `dist/`, uploads, IDE folders, `.claude/settings.local.json`.
2. Run the pre-commit hook: `sh "$(git config core.hooksPath)/pre-commit"`. If `git config core.hooksPath` prints nothing,
   **stop** and ask the user to run `.claude/setup-local.sh`.
3. Commit in a separate command (the guard hook blocks `git add … && git commit`). The message names no AI tool or vendor and
   carries no `Co-Authored-By` trailer or tool footer.
