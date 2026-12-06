---
name: tdd
description: Test-driven development with a red-green loop. Use when /feature implements domain or application logic, when the user wants to build or fix something test-first, mentions "red-green-refactor", or wants integration tests.
---

# Test-Driven Development

TDD is the red → green loop. This skill is the reference that makes that loop produce tests worth keeping: what a good test
is, where tests go, the anti-patterns, and the rules of the loop. Every section applies on every cycle: consult them before
and during the loop, not after.

When exploring the codebase, read `docs/GLOSSARY.md` (if it exists) so test names and interface vocabulary match the
project's domain language, and respect the ADRs in the area you're touching. `docs/CODING_RULES.md` → Testing rules still
apply in full (Testcontainers, never H2; test names `methodOrBehavior_condition_expectedResult`; Arrange / Act / Assert).

## Where TDD applies in this repository

- **Test-first:** domain logic (aggregate methods, state machines, value objects, policies) and application services
  (permission and data-level checks, business-rule conflicts). One behaviour per cycle.
- **Test-with:** migrations, endpoints, event subscribers and frontend components get their tests in the same step, following the
  order of `docs/CODING_RULES.md` → Workflow; write each endpoint's integration test as soon as the endpoint exists.

## What a good test is

Tests verify behavior through public interfaces, not implementation details. Code can change entirely; tests shouldn't. A good
test reads like a specification: `close_tradeWithLoss_negativeRMultiple` tells you exactly what capability exists, and it
survives refactors because it doesn't care about internal structure.

See [tests.md](tests.md) for examples and [mocking.md](mocking.md) for mocking guidelines.

## Seams: where tests go

A **seam** is the public boundary you test at: the interface where you observe behavior without reaching inside. Tests live at
seams, never against internals. In this repository the usual seams are: the aggregate's public methods, the application
service method, the REST endpoint (integration test), the event subscriber, the React component.

**Test only at agreed seams.** The test list in section 8 of the feature spec (`/feature`), approved with the implementation
plan, is the agreement: each entry names its seam. In a `/build-phase` run there is no approved list: test at the seams above. Write no test at a seam that is not on the list; if you find you need a new seam while
implementing, that is a deviation from the plan: stop and ask (as `/feature` §3 says), with a one-line note on what the new
seam catches and what it misses.

When the shape of that interface is itself in question (how deep the module is, where the seam belongs, what the interface
should expose), load the `codebase-design` skill for the vocabulary. It is a reference to consult, not a session to run.

## Anti-patterns

- **Implementation-coupled**: mocks internal collaborators, tests private methods, or verifies through a side channel
  (querying the database instead of using the interface). The tell: the test breaks when you refactor but behavior hasn't
  changed. (An integration test that checks the outbox row is not a side channel: the outbox row *is* the contract the
  Testing rules ask you to prove.)
- **Tautological**: the assertion recomputes the expected value the way the code does (`assertThat(add(a, b)).isEqualTo(a + b)`,
  a constant asserted equal to itself), so it passes by construction and can never disagree with the code. Expected values
  must come from an independent source of truth: a known-good literal, a worked example, the spec.
- **Horizontal slicing**: writing all tests first, then all implementation. Bulk tests verify _imagined_ behavior: you test
  the _shape_ of things rather than user-facing behavior, the tests go insensitive to real changes, and you commit to test
  structure before understanding the implementation. Work in **vertical slices** instead: one test → one implementation →
  repeat, each test a **tracer bullet** that responds to what the last cycle taught you.

## Rules of the loop

- **Red before green.** Write the failing test first, run it, and see it fail for the right reason (an assertion, not a
  compile error you did not expect). Then write only enough code to pass it. Don't anticipate future tests or add
  speculative features.
- **One slice at a time.** One seam, one test, one minimal implementation per cycle.
- **Run the single test while looping** (see the commands in the `diagnosing-bugs` skill, Phase 1), and the module's full
  `verify` at the end of the step.
- **Refactoring is not part of the loop.** It belongs to the review stage (`/review-feature` or `/ship-feature`), not the red → green cycle.
