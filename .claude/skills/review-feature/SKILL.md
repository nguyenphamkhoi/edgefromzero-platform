---
name: review-feature
description: Review and fix one EdgeFromZero platform feature without committing - either its implementation plan (spec section 8, before approval) or its code once /feature left it "In review". Records a review stamp in the spec so /ship-feature can then commit and merge without reviewing again.
argument-hint: <FEATURE-ID> [plan]
disable-model-invocation: true
---

# Review feature: $ARGUMENTS

The first word is the feature ID; the word `plan` selects the plan review. Talk to the user in the language they use;
documents are in English.

This skill is the review half of `/ship-feature` (its steps 0–2), split off so the review runs in its own conversation,
apart from the implementation (`/feature`) and the commit and merge (`/ship-feature`). Trust nothing the implementation
session reports: read the spec and the diff, and run the checks yourself.

Keep the review cheap: start from the spec's section 8 (plan) and section 7 (result); read the diff and the files it
touches, the documents the rules below name, and nothing else.

## Plan mode (`plan`)

Use before the user approves the plan that `/feature` wrote in section 8 (no code yet).

1. Read the spec, its phase plan if any, `docs/CODING_RULES.md`, the ARCHITECTURE sections and DATABASE tables the spec
   names, and the existing files the plan says it will change.
2. Check the plan against them: every acceptance criterion is covered; files are in the order migration → domain →
   application → api → events → tests → frontend and follow the existing patterns; the migration follows DATABASE.md §2 and
   stays in its module's schema; another module is reached only through its `facade` or an event; events go through the
   outbox with an idempotent subscriber; permission and data-level checks are planned; the test list has every case
   CODING_RULES → Testing rules asks for, each with its seam; the documents to update are listed; anything that needs an
   account has a port and a fake adapter.
3. Report the findings, most serious first, each with the rule or spec line it rests on. With the user's agreement, correct
   section 8. Write no code, and do not approve the plan on the user's behalf.

## Code mode (default)

### 0. Starting point

1. Read the spec `docs/features/*/<FEATURE-ID>-*.md`. The status must be `In review`; otherwise stop and say what is missing.
2. Switch to the feature's branch; if it does not exist, stop and ask.
3. Stage the feature's changes (`git add -A`, then unstage anything unrelated) and show `git status --short`.

### 1. Review

Exactly as `/ship-feature` §1: the `code-review` skill with the argument `high`, then the `two-axis-review` skill with the
feature ID; then fix the confirmed findings inside the feature's scope, ask about judgement calls and anything beyond the
spec, and list unrelated problems as follow-ups.

Also check what an assistant that skipped steps tends to miss: domain and application logic without unit tests, an endpoint
without its five test cases, a migration without its `docs/DATABASE.md` update, an event without its ARCHITECTURE §6.4 row,
a SQL statement or import that crosses a module boundary, and claims in section 7 that no command output backs.

### 2. Verify

Run and report the checks of `/ship-feature` §2. Do not stamp while a check fails; use the `diagnosing-bugs` skill when the
cause is not obvious.

### 3. Stamp

1. Stage everything again (`git add -A`, unrelated files unstaged) and compute the fingerprint of the reviewed code, which
   leaves out `docs/features/` so the status changes that follow do not alter it:

   ```bash
   git diff --cached --no-color $(git merge-base main HEAD) -- . ':(exclude)docs/features' | git hash-object --stdin
   ```

2. Add to the spec's section 7, keeping status `In review`:

   ```text
   Review: done on <yyyy-MM-dd>, fingerprint <hash>
   - Findings fixed: <one line each>
   - Findings left to the user / follow-ups: <one line each, or none>
   - Checks: <command> → <result>, one line each
   ```

   A later run of this skill replaces the previous stamp.
3. Do **not** commit.

### 4. Report

Tell the user the findings and what was fixed, the checks and their results, and the next step:
`/ship-feature <FEATURE-ID>`. Any change to the code after the stamp makes the fingerprint differ, and `/ship-feature` then
asks for a new review.
