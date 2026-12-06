---
name: plan-phase
description: Plan one phase of the EdgeFromZero platform's FEATURES.md - write docs/features/phase-<n>/README.md (order, decisions, gaps, end-to-end check) and one spec per feature. Called by /build-phase, which takes the decisions; run alone, it stops for the user's decisions. No code.
argument-hint: <phase-number>
disable-model-invocation: true
---

# Plan phase $ARGUMENTS

You are planning **Phase $ARGUMENTS** of the EdgeFromZero platform. This is step 1 of the process in
`docs/features/README.md`. You write documents only: no production code, no migrations, no commits.

Work in the edgefromzero-platform repository: the folder that contains `docs/FEATURES.md`. All paths below are relative to
it. Documents are written in English; talk to the user in the language they use.

If no phase number was given, take the first phase of the phase overview table in `docs/FEATURES.md` that is not `Done`, and
say which one.

## 1. Read first

1. `docs/features/README.md`: the process, the status values and the templates. Follow the templates exactly.
2. `docs/FEATURES.md`: the Definition of Done, the phase overview and the whole Phase $ARGUMENTS section (features,
   acceptance criteria). Skim the other phases to see what this phase depends on and what depends on it.
3. `docs/ARCHITECTURE.md`: at least §3 (modules and boundaries), §6 (communication and the event catalog), §7 (security),
   and every section the phase touches.
4. `docs/DATABASE.md`: the conventions (§2) and the schemas of the modules in this phase.
5. The ADRs in `docs/adr/`, `docs/CODING_RULES.md`, `docs/WAITING_ON_USER.md`, and `docs/GLOSSARY.md` if it exists (use its
   terms in every document you write).
6. The previous phase's `docs/features/phase-<n-1>/README.md`, if it exists: its closing report and carried-over items.
7. The existing code of the modules involved (`backend/src/main/java/com/edgefromzero/<module>`, `common`, the frontend's
   `src/shared` and features), so the plan matches what is really there.

If `docs/features/phase-$ARGUMENTS/` already exists, do not overwrite it: show what exists and ask whether to update it or
stop (from `/build-phase`: resume instead, its §0.2).

## 2. Analyse (the planning checklist)

Work out, with reasons:

1. **Order of work**: by dependency. Shared code and tables first, producers of events before their subscribers, backend
   before the frontend that needs it.
2. **Decisions needed before coding**: storage choices, conventions not yet written, anything a feature needs that does not
   exist yet. For each: two or three options, their trade-offs, and your recommendation. A new library or outside service
   is never the recommendation unless ARCHITECTURE §2 already lists it (CODING_RULES → Do not). Note where a throwaway
   `/prototype` (a state machine, a page layout) or a `/research` note (facts from official documentation) would help.
3. **Money, accounts and secrets**: everything the phase needs that costs the user money or needs an account or a secret
   (OAuth clients, SMTP credentials, the VPS, DNS, storage keys). Each gets a port with a fake or local adapter, and a row in
   `docs/WAITING_ON_USER.md`.
4. **Gaps and conflicts**: documents that are incomplete, contradict each other, or contradict the code.
5. **Dependencies on other phases**: what this phase needs that a later phase builds, and an interim solution that does
   not break the boundary rules.
6. **End-to-end check**: the user flow that proves the phase works, as concrete requests or UI steps with expected results.
7. **Carry-overs**: items from the previous phase's closing report: assign each to a feature of this phase or defer it.

## 3. Write the documents

1. `docs/features/phase-$ARGUMENTS/README.md` from the phase-plan template. The order table has the branch of every feature
   (`feat/phase-$ARGUMENTS/build`); decisions go into §3; money, accounts and secrets into §5; the end-to-end check into §6;
   the carry-overs into §8.
2. One spec per feature of the phase, `docs/features/phase-$ARGUMENTS/<FEATURE-ID>-<kebab-case-name>.md`, from the lite spec
   template (README §7.3):
   - Copy the acceptance criteria from `FEATURES.md` word for word, then add the rules and criteria they imply. Mark what
     you added as derived.
   - Fill API, Data and events, Security and Frontend from ARCHITECTURE and DATABASE. Name real schemas, tables, columns,
     event types and permissions.
   - Leave Result empty. Status `Planned`.
3. In `docs/features/README.md` §1, add the row of this phase in the phase table (link to the plan, status).
4. Under the Phase $ARGUMENTS heading of `docs/FEATURES.md`, add one line:
   `Plan and specs: [docs/features/phase-$ARGUMENTS/](features/phase-$ARGUMENTS/README.md)` if it is not there yet.

## 4. Decisions

**From `/build-phase` (every phase of this project):** take your recommendation for each decision, write it into §3 with a
one-line reason, write the ADRs it needs (`docs/adr/README.md`; a row in the ADR table of `docs/README.md`; the right
section of `ARCHITECTURE.md`), and go on without asking.

**Run alone by the user:** present the order of work, the gaps, the cross-phase dependencies and the files written, then put
the decisions to the user with the `grilling` skill (rounds of numbered questions, each with options and a recommendation).
Use the `domain-modeling` skill while the answers come in. Record the answers as above. Do not commit.
