---
name: retro
description: "Retrospective on a coding session or a whole phase: suggest improvements to the coding assistant's environment (navigation, automated checks, coding rules, steering files, tooling), most severe first. Use when the user asks for a retro, or when /close-phase reaches its retrospective step."
---

The user has asked for a **retrospective**. You are suggesting improvements to the coding assistant's **environment** to
improve future runs. Talk to the user in the language they use.

## Steps

1. Call the Skill tool with `writing-for-agents` for the writing style guide.

2. Read the primary sources for what the user specifies:
   - **A session** (the default: the current one). Earlier sessions are in the transcript files on this machine
     (`~/.claude/projects/<project>/*.jsonl`).
   - **A phase** (from `/close-phase`): the Results (section 7) of every spec of the phase, the review
     findings, the phase plan's §4 gaps and §10 notes, the commits of the phase (`git log --first-parent main`), and the current session.

3. Look for candidates for improvement in these categories.

- **Navigation**: how easy was it to find the right files? Are there hidden dependencies between files? Would a
  **navigation pointer** (a line in a skill, `docs/README.md` or a document) make it easier? _Use when_ the session took a
  long time to find a piece of information.
- **Automated checks**: are there automated checks that could catch the errors that were made? Compiler, Spotless, ESLint,
  `tsc`, ArchUnit rules, tests, a Claude Code hook (`.claude/settings.json`)? Read the repository's own check commands first
  (`backend/pom.xml` plugins, `frontend/package.json` scripts, `.github/workflows/`), so a check that already exists but sits
  unwired or silently broken is the finding, not a reinvention. _Use when_ a mistake was made that an automated check could
  have caught.
- **Coding rules**: should the **reviewer** (`two-axis-review`) be given a new rule to enforce? Should an existing rule be
  removed or clarified? Classify the violation first: a **mechanical** one (a fixed syntactic pattern, a banned API, an import
  shape, a package rule) gets a deterministic check, full stop: an ArchUnit rule in `common-test`, an ESLint rule, a hook, or
  a CI step, whichever is cheapest. Default to building the check over writing the rule. Reserve `docs/CODING_RULES.md` for
  genuine **judgement calls** (cross-file consistency, "matches the surrounding style", anything no check could ever
  substitute for). _Use when_ the review failed to catch a mistake.
- **Always-loaded instructions**: `CLAUDE.md` (committed; it imports `docs/CODING_RULES.md` and `.claude/working-notes.md`) and `~/.claude/CLAUDE.md` load in
  every session. Are there instructions that should move into a skill, a document reached by a pointer, or an automated check
  instead? _Use when_ these files are large.
- **Tool economy**: were there expensive tool calls that could be streamlined (whole-file reads of `docs/DATABASE.md`, full
  `./mvnw clean verify` when the module check `-Dmodule=<module>` or one test was enough)? _Use when_ an expensive tool call was made.
- **No-ops**: look for instructions in skills and steering files that don't change behaviour. _Use when_ they are large and
  unwieldy.
- **Information access**: look for opportunities to give more access to information: the app's logs, the outbox and
  dead-letter tables, read-only database queries, the CI run logs. _Use when_ a crucial piece of information was not available.

4. Present these candidates to the user, in order of severity, each with the concrete change you propose (file and wording).
   From `/close-phase`, they also go into the phase's open items (§6 of that skill).

## Reference

### Implementation vs review

All work goes through two stages: implementation (`/feature`) and review (`/ship-feature`). The implementation step has the
most **context pressure**: it explores, writes code, and debugs failures. The review step has the least: it receives a diff.
So the review step should be responsible for imposing coding rules, not the implementation step.

### Files in this repository

- `CLAUDE.md` (local) and `~/.claude/CLAUDE.md`: pushed into every session's context. Keep them for pointers and hard rules.
- `docs/CODING_RULES.md`: the shared rules, read by everyone and by `two-axis-review`.
- `docs/`: reference documents, pointed to by other files. Look for an existing document before writing a new one. Documents
  in `docs/` never name the coding assistant (CODING_RULES → Documentation and the no-trace rule).
- `.claude/skills/`: the workflow and discipline skills; `.claude/README.md` lists them and when to run each.
