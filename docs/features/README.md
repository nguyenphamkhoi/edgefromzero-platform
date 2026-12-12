# Feature specs and phase plans

> How a phase of [`FEATURES.md`](../FEATURES.md) becomes working software: a plan per phase, a short spec per feature, and
> one run that plans, builds, closes and merges the phase. `FEATURES.md` stays the backlog and the source of scope; the
> files here refine it, record the decisions taken while building, and track the status of each feature.

## 1. Layout

```text
docs/features/
├── README.md                    # this page: the process, the status values and the templates
├── phase-1/
│   ├── README.md                # the phase plan: order, decisions, gaps, end-to-end check, closing report, notes
│   ├── IDN-01-register.md       # one spec per feature: <FEATURE-ID>-<kebab-case-name>.md
│   └── …
├── phase-2/ …
└── later/                       # specs of features built alone (FEATURES.md → Later)
```

- Feature IDs never change: they appear in commit messages.
- Per-phase plans are **not** written in advance: the run of a phase writes its own plan at its start, from the code as it
  is then.

| Phase | Plan | Status |
|---|---|---|
| 1 — Foundation, identity, admin core, deploy | [phase-1/README.md](phase-1/README.md) | Done |
| 2 — Community | [phase-2/README.md](phase-2/README.md) | Done |
| 3 — Trading journal | [phase-3/README.md](phase-3/README.md) | In progress |
| 4 — Migration and launch | [phase-4/README.md](phase-4/README.md) | In progress |

(The planning step replaces the row of the phase it plans.)

## 2. The steps of a phase

```mermaid
flowchart LR
  plan["1. Plan<br/>phase README + lite specs<br/>decisions taken → §3, ADRs"] --> build["2. Build each feature<br/>slices A backend, B second module,<br/>C frontend; module checks"]
  build -->|next feature| build
  build -->|all Done or Blocked| close["3. Close<br/>review, full checks, end-to-end,<br/>documents, retrospective"]
  close --> merge["4. Merge into main, push<br/>(CI, deploy to beta)"]
```

1. **Plan.** Read the phase in `FEATURES.md`, the architecture, the database draft, the ADRs, the previous closing report
   and the code. Write the phase plan and one lite spec per feature. Take every decision (the recommended option, with a
   one-line reason in §3; an ADR when [`adr/README.md`](../adr/README.md) asks for one). Anything that needs the owner's
   money, an account or a secret gets a port with a fake or local adapter and a row in
   [`WAITING_ON_USER.md`](../WAITING_ON_USER.md). Commit `docs: plan phase <n>`.
2. **Build.** For each feature in order, cut it into slices (A: backend of one module; B: a subscriber or change in a
   second module; C: frontend), each built by a fresh worker with only that slice's checks. Green → status `Done`, one
   commit per feature. Red after one fix attempt → `Blocked`, the work stashed, the next feature.
3. **Close.** A correctness review of the whole branch; the full backend and frontend checks; the stack started and the
   end-to-end check run; every document brought up to date with the code; a retrospective; the closing report.
4. **Merge.** Into `main` with `--no-ff` when every check that could run is green and nothing is `Blocked`; push `main`,
   which runs CI and deploys to beta.

## 3. Status values

| Status | Meaning |
|---|---|
| `Planned` | Spec written |
| `Done` | Committed on the phase branch with its checks green |
| `Done (unverified: <check>)` | Committed, but a check could not run on the machine (a missing tool); the check is in WAITING_ON_USER |
| `Blocked` | Checks stayed red after one fix attempt; the work is stashed (the stash name is in the spec's Result); features that depend on it are `Blocked` too; the phase is not merged |
| `In progress`, `In review` | Only for a feature built alone with `/feature` (§6) |

The status is kept in three places that must agree: the spec's header, the phase plan's order table, and the phase
overview of `FEATURES.md` (phase level).

## 4. Template: phase plan (`phase-<n>/README.md`)

```markdown
# Phase <n> — <name>

| | |
|---|---|
| Status | In progress · Done |
| Mode | Lite ([features/README.md](../README.md) §7) |
| Modules | <modules touched> |
| Source | [FEATURES.md](../../FEATURES.md) → Phase <n> |
| Goal | <the goal and demoable result from the phase overview> |

## 1. Scope
What the phase delivers, and what it leaves to later phases or to the Later list.

## 2. Order of work
| # | Feature | Spec | Depends on | Branch | Status |
|---|---|---|---|---|---|

Why this order: one line per non-obvious dependency.

## 3. Decisions
| # | Question | Options | Decision (taken) and reason | Recorded in |
|---|---|---|---|---|

## 4. Gaps and conflicts in the documents
Numbered; each with the fix applied.

## 5. Money, accounts, secrets and missing tools
| Need | Fake or local adapter used now | Row in WAITING_ON_USER |
|---|---|---|

## 6. End-to-end check
The user flow, step by step (requests or UI actions with expected results), run at the close.

## 7. Risks
What could make the phase fail or cost more than planned, and the mitigation.

## 8. Carried over from earlier phases
Items from the previous closing report, each assigned to a feature or deferred again.

## 9. Closing report
Checks run and their results (and the ones that could not run), the end-to-end result, acceptance status, documents
updated, the retrospective's proposals, open items carried over.

## 10. Orchestrator notes
### Standing constraints
### Open follow-ups
### Log
```

## 5. Where things are recorded

| What | Where |
|---|---|
| A decision taken during a phase | The phase plan's §3; an ADR when [`adr/README.md`](../adr/README.md) asks for one, with a row in the ADR table of [`docs/README.md`](../README.md) |
| A deviation from a document while building | The spec's §7 Result |
| Something that needs the owner's money, an account, a secret, a tool or an approval | [`WAITING_ON_USER.md`](../WAITING_ON_USER.md), and the phase plan's §5 |
| What a resumed run must remember | The phase plan's §10 Orchestrator notes |
| An open item at the close | The phase plan's §9, then §8 of the next phase's plan |

## 6. A feature built alone

`/feature <ID>` builds one feature outside a phase run (a Later feature, the fix of a `Blocked` one): its spec (lite
template, in `later/` or its phase folder) gets a `## 8. Implementation plan` that the owner approves before coding; then
`/review-feature <ID>` and `/ship-feature <ID>` review, commit and merge it on its own branch. Status `Planned` →
`In progress` → `In review` → `Done`.

## 7. Lite mode (every phase)

### 7.1 What it keeps and what it drops

| Kept | Dropped |
|---|---|
| Every architecture, boundary, security, testing and documentation rule of CODING_RULES; the no-trace rule and the git hooks; the ADRs | Approval stops; per-feature branches and merges; per-feature reviews (one review of the whole phase at the close); per-feature end-to-end checks (one at the close); learning documents and build guides |

### 7.2 Slices and checks

| Slice | Contains | Its checks |
|---|---|---|
| A | Backend of one module: migration → domain → application → api → events → tests; `sh scripts/gen-api.sh` last when C follows | `(cd backend && ./mvnw clean verify -Dmodule=<module>)`, `spotless:check` |
| B | A subscriber or other change in a second module | The same for that module |
| C | Frontend: routes, pages, components, tests | `corepack pnpm format:check`, `lint`, `typecheck`, `test`, and `build` when routes or imports changed |

The whole `./mvnw clean verify` runs once per phase, at the close (and in CI on every push).

### 7.3 Template: lite feature spec

```markdown
# <FEATURE-ID> — <Feature name>

| | |
|---|---|
| Phase | <n> — <phase name> |
| Module | <module> (+ frontend) |
| Status | Planned |
| Depends on | <feature IDs, or —> |
| Source | [FEATURES.md](../../FEATURES.md) → Phase <n>, <FEATURE-ID> |

## 1. Goal
One or two sentences: who can do what.

## 2. API
| Method | Path | Access (permission or public) | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|

## 3. Rules and acceptance criteria
- [ ] <copied from FEATURES.md, word for word>
- [ ] <derived from the rules> (derived)

## 4. Data and events
Schema, tables and columns (DATABASE.md section), migration file name; events published and subscribed to.

## 5. Security
Permissions, data-level checks, audit events, rate limits.

## 6. Frontend
Routes, pages, components, the lazy chunk they belong to; or —.

## 7. Result
Filled when built: files changed in summary, migration, events, commands run and their results, deviations, follow-ups,
commit. Checks that could not run, and why.
```
