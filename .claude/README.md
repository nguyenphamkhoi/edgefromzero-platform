# Assistant setup for edgefromzero-platform

Committed on purpose (see the top of `CLAUDE.md`); `.claude/settings.local.json` stays local. The process the skills
follow is in `docs/features/README.md`, written without naming any tool, so it can also be followed by hand.

## Before the first use

1. Open `edgefromzero-platform` as the editor folder (the `work` skill does it: `/work platform`), then start a new
   conversation, so `CLAUDE.md`, the skills and `settings.json` load.
2. Once per clone: `.claude/setup-local.sh` (sets `core.hooksPath` to `.claude/hooks/git`). `.claude/setup-local.sh check`
   must print `local setup OK`.
3. Read `docs/WAITING_ON_USER.md`.

## Skills

| Skill | Started by | What it does |
|---|---|---|
| `/build-phase <n>` | you | A whole phase in lite mode: plan, one sub-agent per feature slice, close, merge into `main`, push |
| `/plan-phase <n>` | `/build-phase` (or you) | The phase plan and one lite spec per feature |
| `/close-phase <n>` | `/build-phase` (or you) | Full checks, end-to-end check, documents brought up to date, retrospective, closing report |
| `/feature <ID>` | you | One feature alone, on its own branch, with an approval stop on its plan |
| `/review-feature <ID> [plan]` | you | The review half of `/ship-feature`, with a review stamp |
| `/ship-feature <ID>` | you | Review, verify, commit, merge, push one feature |
| `tdd`, `diagnosing-bugs`, `two-axis-review`, `domain-modeling`, `grilling`, `retro`, `codebase-design`, `writing-for-agents` | the workflow skills, or you | Disciplines: test-first, diagnosis loop, review on two axes, glossary, decision rounds, retrospective, deep modules, writing for agents |
| `/prototype`, `/research` | you, when a phase plan proposes it | A throwaway prototype; a cited note in `docs/research/` |

The discipline skills are adapted from mattpocock/skills (MIT): `skills/THIRD-PARTY-NOTICES.md`.

## Hooks

| Hook | Runs | Blocks |
|---|---|---|
| `hooks/guard-git.mjs` | before every shell command of the assistant (`settings.json`) | a commit, merge, tag or branch command naming "claude" or "anthropic"; a `Co-Authored-By` trailer; a staged line or path with those words outside `.claude/` and `CLAUDE.md`; `git add` and `git commit` in one command; force push, `reset --hard`, `clean -f` |
| `hooks/guard-writes.mjs` | same | a shell write (`>`, `tee`, `sed -i`) into `backend/`, `frontend/src/` or `docs/`: use the Write and Edit tools |
| `hooks/git/pre-commit`, `commit-msg`, `pre-push` | every commit and push, whatever tool runs git (`core.hooksPath`) | the same no-trace checks; a subject that is not a conventional commit; a force push |

`hooks/no-trace.mjs` holds the checks both share. Never use `--no-verify`.
