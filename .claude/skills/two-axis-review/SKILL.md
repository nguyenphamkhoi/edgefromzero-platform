---
name: two-axis-review
description: "Review a feature's changes against main along two separate axes, run as parallel sub-agents: Standards (does the code follow docs/CODING_RULES.md and the architecture rules, plus a code-smell baseline?) and Spec (does it implement exactly what the feature spec asks, no less and no more?). Use when /review-feature or /ship-feature reaches its review step, or when the user asks to check a branch against its spec or the coding rules."
---

Two-axis review of a feature's changes:

- **Standards**: does the code conform to this repository's documented rules?
- **Spec**: does the code faithfully implement the feature spec in `docs/features/`?

Both axes run as **parallel sub-agents** so they don't pollute each other's context, then this skill aggregates their
findings. It complements the built-in bug review (`/code-review`): that one hunts correctness bugs, this one checks rules and
scope. Talk to the user in the language they use.

## Process

### 1. Pin the diff

The fixed point is the merge-base with `main` unless the user names another ref. In this repository the feature's changes are
usually **staged but not committed** (`/ship-feature` stages them before the review), so compare the index with the
merge-base:

- Changes staged, not committed: `git diff --cached $(git merge-base main HEAD)`
- Changes committed on the branch: `git diff $(git merge-base main HEAD)...HEAD`, plus `git log main..HEAD --oneline`

Pick the form that matches the state (`git status --short`), write the exact command down once, and check that the diff is
non-empty. A bad ref or an empty diff should fail here, not inside two parallel sub-agents.

### 2. Identify the spec

1. The feature ID passed as argument, or the one in the branch name (`feat/<FEATURE-ID>-…`): read
   `docs/features/*/<FEATURE-ID>-*.md` (its section 3 acceptance criteria, and its section 8 plan when there is one).
2. A path the user passed.
3. If nothing is found, ask the user. If there is no spec, skip the Spec sub-agent and report "no spec available".

### 3. Identify the standards sources

- `docs/CODING_RULES.md` (always).
- The hard rules of `docs/ARCHITECTURE.md` the diff touches (module boundaries and facades, outbox / inbox, events,
  security, data conventions), `docs/DATABASE.md` §2 when a migration is in the diff, ARCHITECTURE §6 when an event is.
- The ADRs in `docs/adr/` in the area of the diff.

On top of what the repository documents, the Standards axis always carries the **smell baseline** below: a fixed set of
Fowler code smells (_Refactoring_, ch.3). Two rules bind it:

- **The repository overrides.** A documented rule always wins; where it endorses something the baseline would flag (records
  for DTOs, thin controllers delegating to one application method, package by feature), suppress the smell.
- **Always a judgement call.** Each smell is a labelled heuristic ("possible Feature Envy"), never a hard violation. Skip
  anything tooling already enforces (Spotless, ESLint, Prettier, `tsc`, ArchUnit).

Each smell reads *what it is* → *how to fix*; match it against the diff:

- **Mysterious Name**: a method, variable, or type whose name doesn't reveal what it does or holds. → rename it; if no honest
  name comes, the design's murky.
- **Duplicated Code**: the same logic shape appears in more than one hunk or file in the change. → extract the shared shape,
  call it from both.
- **Feature Envy**: a method that reaches into another object's data more than its own (for example an application service
  computing what the aggregate should decide). → move the method onto the data it envies.
- **Data Clumps**: the same few fields or parameters keep travelling together (a type wanting to be born). → bundle them into
  one record, pass that.
- **Primitive Obsession**: a primitive or string standing in for a domain concept that deserves its own type (an email, a
  code, an amount of money). → give the concept its own small value object.
- **Repeated Switches**: the same `switch`/`if`-cascade on the same type recurs across the change. → replace with
  polymorphism (a `sealed` hierarchy), or one map both sites share.
- **Shotgun Surgery**: one logical change forces scattered edits across many files in the diff. → gather what changes
  together into one module.
- **Divergent Change**: one file or class is edited for several unrelated reasons. → split so each changes for one reason.
- **Speculative Generality**: abstraction, parameters, or hooks added for needs the spec doesn't have. → delete it; inline
  back until a real need shows.
- **Message Chains**: long `a.b().c().d()` navigation the caller shouldn't depend on. → hide the walk behind one method on the
  first object.
- **Middle Man**: a class or method that mostly just delegates onward, beyond what the layering rules require. → cut it,
  call the real target direct.
- **Refused Bequest**: a subclass or implementer that ignores or overrides most of what it inherits. → drop the inheritance,
  use composition.

### 4. Spawn both sub-agents in parallel

Issue both sub-agent calls together, in the foreground, with the model set to `opus` (a review finds what a cheaper model
wrote), and aggregate the reports they return. If this assistant cannot start sub-agents, run the axes one after the other
with the same briefs: finish and write down the Standards report before
reading the spec for the Spec axis.

**Standards sub-agent prompt** includes:

- The exact diff command from step 1.
- The list of standards files from step 3, **plus the smell baseline from step 3** pasted in full (the sub-agent has no
  other access to it).
- The brief: "Report, per file/hunk where relevant, (a) every place the diff violates a documented rule: cite the rule (file
  + section + the rule); and (b) any baseline smell you spot: name it and quote the hunk. Distinguish hard violations from
  judgement calls: documented-rule breaches can be hard, but baseline smells are always judgement calls, and a documented
  rule overrides the baseline. Skip anything tooling enforces. Under 400 words."

**Spec sub-agent prompt** includes:

- The exact diff command from step 1.
- The path of the spec (and the slice number, if any).
- The brief: "Report: (a) acceptance criteria (section 5), business rules (section 4), endpoints (section 3), events
  (section 7), security and data-level checks (section 8), tests (section 10) or documents (section 11) the spec asks for that
  are missing or partial; (b) behaviour in the diff that wasn't asked for (scope creep); (c) requirements that look
  implemented but where the implementation looks wrong. Quote the spec line for each finding. Under 400 words."

If the spec is missing, skip the Spec sub-agent and note this in the final report.

### 5. Aggregate

Present the two reports under `## Standards` and `## Spec` headings, verbatim or lightly cleaned. Do **not** merge or rerank
findings, because the two axes are deliberately separate (see _Why two axes_).

End with a one-line summary: total findings per axis, and the worst issue _within each axis_ (if any). Don't pick a single
winner across axes: that's the reranking the separation exists to prevent.

## Why two axes

A change can pass one axis and fail the other:

- Code that follows every rule but implements the wrong thing → **Standards pass, Spec fail.**
- Code that does exactly what the spec asked but breaks the project's conventions → **Spec pass, Standards fail.**

Reporting them separately stops one axis from masking the other.
