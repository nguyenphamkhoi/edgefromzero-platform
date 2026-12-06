---
name: ship-feature
description: Review, fix, verify, commit and merge one EdgeFromZero platform feature that /feature left "In review" - code review at high effort (skipped when /review-feature stamped the same code), pre-commit checks, conventional commit with the feature ID, merge into main, push, status Done.
argument-hint: <FEATURE-ID>
disable-model-invocation: true
---

# Review and merge feature: $ARGUMENTS

The argument is the feature ID. Work in the edgefromzero-platform repository: the folder that contains `docs/FEATURES.md`.
Talk to the user in the language they use; commit messages and documents are in English.

## 0. Check the starting point

1. Find and read the spec `docs/features/*/<FEATURE-ID>-*.md`.
2. The status must be `In review`. If it is `Planned` or `In progress`, stop and tell the user to finish `/feature` first;
   if it is `Done`, say so and stop.
3. The current branch must be the feature's branch. If not, switch to it; if it does not exist, stop and ask.
4. Stage the feature's changes (`git add -A`, then unstage anything unrelated) and show `git status --short`.

## 1. Review

First look for a review stamp (`Review: done on <date>, fingerprint <hash>`) in the spec's section 7, written by
`/review-feature`. If there is one, compute the fingerprint of the staged code:

```bash
git diff --cached --no-color $(git merge-base main HEAD) -- . ':(exclude)docs/features' | git hash-object --stdin
```

- **Same hash:** the code is what was reviewed. Report the stamp's findings and checks, skip this step and §2, go to §3.
- **Different hash:** the code changed after the review. Stop and tell the user to run `/review-feature <FEATURE-ID>` again
  (or go on with the review below, if the `code-review` skill is available).

Without a stamp: if the `code-review` skill is not available, stop and tell the user to run `/review-feature <FEATURE-ID>`
where it is. Otherwise review here, two reviews one after the other, on the staged changes:

1. The `code-review` skill with the argument `high`: correctness bugs.
2. The `two-axis-review` skill with the feature ID: **Standards** (CODING_RULES, module boundaries, code smells) and
   **Spec** (acceptance criteria met, nothing beyond the spec).

Then fix every confirmed finding inside the feature's scope. A judgement call (a smell), a finding that changes behaviour
beyond the spec, or one you disagree with: list it for the user with your reasoning and ask. Unrelated problems in existing
code: list them as follow-ups.

## 2. Verify again

- `(cd backend && ./mvnw clean verify -Dmodule=<module>)` per module changed (the whole `./mvnw clean verify` when
  `common/` or `pom.xml` changed) and `(cd backend && ./mvnw spotless:check)`.
- Frontend changes: in `frontend/`, `corepack pnpm format:check`, `lint`, `typecheck`, `test`, `build`.
- A fix that touched an endpoint, a subscriber or a migration: repeat the endpoint calls of the spec on the local stack.
- Stop any process you started. Do not continue while a check fails (`diagnosing-bugs` when the cause is not obvious).

## 3. Pre-commit checks

Stage again (`git add -A`) and check all of these; fix or ask before going on:

- Nothing that must not be committed is staged: `.env`, keys (`*.pem`, `*.key`), credentials, `target/`, `node_modules/`,
  `dist/`, uploads, IDE folders, `.claude/settings.local.json`.
- Only the feature's changes are staged.
- No-trace rule: the staged diff outside `.claude/` and `CLAUDE.md`, and the commit message, name no AI tool or vendor (the
  words are in `.claude/hooks/no-trace.mjs`); no `Co-Authored-By` trailer or tool footer. Run the pre-commit hook now:
  `sh "$(git config core.hooksPath)/pre-commit"`. If `git config core.hooksPath` prints nothing, stop and ask the user to
  run `.claude/setup-local.sh`.
- A staged migration comes with `docs/DATABASE.md`; a new event with its ARCHITECTURE §6.4 row.
- Every acceptance criterion of the spec is met.

## 4. Status, commit, merge

1. Set the status `Done` in the spec (and its phase plan, and `docs/FEATURES.md`); add to section 7 the review findings
   fixed, the final checks and "merged into main on <date>".
2. Stage with `git add`, then commit in a **separate** command (the hook blocks `git add … && git commit`):

   ```text
   feat(<scope>): <FEATURE-ID> <short summary>       # scope: identity, content, forum, journal, notification,
                                                      # admin, platform, frontend, deploy, ci
   - <what changed, one line per main point>
   - Migration: <file> / Events: <types> / Tests: <summary>
   ```

3. `git push -u origin <branch>`.
4. Merge: `git switch main`, `git pull --ff-only origin main`, `git merge --no-ff --no-edit <branch>`,
   `git push origin main` (the push deploys to beta once the deploy secrets exist, `docs/DEPLOYMENT.md`). If the merge
   conflicts, stop and show the conflicts. If `gh` is available, ask first whether the user prefers a pull request.
5. Check the merge commit message for the no-trace words and trailers.

## 5. Report

Tell the user: the review findings and what was fixed, the checks and their results, the commit and merge hashes, and that
the push to `main` runs CI (and the beta deployment) on GitHub Actions.
