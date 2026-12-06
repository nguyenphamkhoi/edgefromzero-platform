# Working notes

How the user wants the assistant to work in this repository. `CLAUDE.md` imports this file, so every machine gets it with
the clone. Add a note here, not only to the local memory, when it must hold on other machines too.

## Lite mode for every phase

Every phase runs in lite mode: `/build-phase <n>` plans, builds, closes and merges the whole phase in one run
(`docs/features/README.md` §7). One branch `feat/phase-<n>/build`, one fresh sub-agent per feature slice, one commit per
feature, merged into `main` with `--no-ff` and `main` pushed when every check is green. There is no four-step or hybrid
mode in this project; `/feature`, `/review-feature` and `/ship-feature` exist for one feature built alone (a later feature,
the fix of a `Blocked` one).

- **Why:** a personal project with one owner, who reviews the decisions and the result at the end instead of at each step.
- **How to apply:** never stop a phase run for a decision. Take the recommended option, record it (phase plan §3, an ADR
  when `docs/adr/README.md` asks for one) and continue. Keep the architecture, security and testing rules.

## No questions; only money, accounts and secrets wait

Work without asking. Stop only for what needs the user's money, an account or a secret (a VPS, a DNS change, OAuth client
ids, SMTP credentials, deploy keys, a paid API). Build it behind a port with a fake or local adapter, add a row to
`docs/WAITING_ON_USER.md` (what, why, which feature, what to do), and continue. A tool missing on the machine (Docker,
`gh`) is the same: note it there, record which checks could not run, and continue.

- **Why:** the user wants phases to finish without supervision and reads the waiting list when they have time.
- **How to apply:** a library or outside service outside `docs/ARCHITECTURE.md` §2 is a question for that list too; take
  the option that needs none meanwhile. Never add a secret to the repository or to GitHub yourself.

## Two machines: the home Mac without Docker, the work machine with it

The home Mac has no Docker, by the user's choice (too heavy). There a phase builds what it can: unit tests run, the
integration tests are written, and features whose checks could not run are committed as `Done (unverified: <check>)`
and pushed on `feat/phase-<n>/build` after every commit. The phase never closes or merges there. On the work machine
(with Docker) the same `/build-phase <n>` fetches the branch, re-verifies the unverified features, closes and merges
(`.claude/skills/build-phase/SKILL.md` §0.2, §2.5, §3).

- **Why:** a push to `main` deploys, so unverified code must not reach it; and the user moves between machines daily.
- **How to apply:** start every session with `git fetch origin` and `git pull --ff-only` on the branch in use; push
  before stopping, so the other machine continues from the latest state.

## Commit follow-ups on the current branch

When a follow-up depends on a branch that is not merged yet, make the change on that branch, commit it and push it, so it
reaches `main` with that branch. Never ask the user to remind you later.

- **Why:** the user cannot remember to remind you, so deferred work gets lost.
- **How to apply:** before committing on a branch that `main` has moved past, merge `origin/main` into it first if the
  change touches the same files.

## Global skills and rules come from EduMng

The global skills (`lang-mode`, `work`, the generic `git-flow` and `jira-ticket`) and the global rules file
`~/.claude/CLAUDE.md` have one source: the EduMng repository, whose `.claude/setup-local.sh` installs them. This
repository's `.claude/setup-local.sh` installs only its own git hooks. Never copy a global skill or the global rules here.

## The old static blog

`../edgefromzero.dev` (Astro, Cloudflare Pages) stays live and untouched until the DNS cut-over of Phase 4. Read it for
content and URLs; never edit it from this repository. Its email list is in Kit (not Resend), and its comments are Giscus
discussions, which are not imported.
