# Architecture Decision Records

One file per decision: `NNNN-short-title.md`, numbered in order, never renumbered. An accepted ADR is not edited. To change
a decision, write a new ADR that supersedes it and set the old one's status to `Superseded by NNNN`.

Write an ADR when a change touches `docs/ARCHITECTURE.md`: a new library or infrastructure, a new module, or a change to
communication, security or data conventions. Smaller decisions go into the phase plan's §3.

## Template

````markdown
# NNNN. Title

- Status: Proposed | Accepted | Superseded by NNNN
- Date: yyyy-MM-dd
- Feature: <FEATURE-ID, if any>

## Context
What problem or constraint makes this decision necessary.

## Decision
What we decided, in one or two sentences, then the details.

## Consequences
What becomes easier, what becomes harder, follow-up work.
````

The table of all ADRs is in [`docs/README.md`](../README.md).
