---
name: prototype
description: Build a throwaway prototype to answer a design question - a single HTML file that drives a state model or saga through hard cases, or several radically different UI variations of one page.
argument-hint: <the question to answer>
disable-model-invocation: true
---

# Prototype

A prototype is **throwaway code that answers a question**. The question decides the shape. Talk to the user in the language
they use.

When to run it in this repository: when a phase plan names it (for example the post workflow draft → review → scheduled →
published, the moderation flow of a report, the trade form with its plan and review parts, a page layout you cannot
picture).

## Pick a branch

Identify which question is being answered, using the user's prompt, the surrounding code, or by asking if the user is around:

- **"Does this logic / state model feel right?"** → [LOGIC.md](LOGIC.md). Build a single shareable HTML file (free-play buttons
  plus tabbed guided walkthroughs) that pushes the state machine through cases that are hard to reason about on paper, and
  that a non-developer can drive. Start from the states and transitions in `docs/FEATURES.md`, `docs/DATABASE.md` and the business rules
  of the specs; label everything with the terms of `docs/GLOSSARY.md`.
- **"What should this look like?"** → [UI.md](UI.md). Generate several radically different UI variations on a single route,
  switchable via a URL search param and a floating bottom bar.

The two branches produce very different artifacts, so getting this wrong wastes the whole prototype. If the question is
genuinely ambiguous and the user isn't reachable, default to whichever branch better matches the surrounding code (a backend
module → logic; a page or component → UI) and state the assumption at the top of the prototype.

## Rules that apply to both

1. **Throwaway from day one, and clearly marked as such.** Work on a branch that is never merged:
   `chore/phase-<n>/prototype-<name>` when it serves a phase's decision, `chore/prototype-<name>` otherwise. Locate the code
   close to where it would be used, but name it so a casual reader can see it's a prototype (`prototype` in the file or route
   name). A logic prototype can also live outside the repository (the OS temp directory) when it is only for you.
2. **Trivial to run.** A UI prototype starts with `corepack pnpm dev` in `frontend/` and a URL. A logic demo is a single HTML
   file the user double-clicks. Either way, no thinking required to start it.
3. **No persistence by default.** State lives in memory. Persistence is the thing the prototype is _checking_, not something
   it should depend on.
4. **Skip the polish.** No tests, no error handling beyond what makes the prototype _runnable_, no abstractions. The point is
   to learn something fast. The project's coding rules apply to the real code that follows, not to the prototype.
5. **Surface the state.** After every action (logic) or on every variant switch (UI), print or render the full relevant state
   so the user can see what changed.
6. **Capture it when done.** Record the verdict and the question it settled where the decision lives: the phase plan §3
   (Decision column), the spec's Open questions or business rules, or an ADR when `docs/adr/README.md` requires one. Name the
   prototype branch there as the primary source. Commit the prototype to its branch (when the user asks), never to `main`;
   `main` keeps only the validated decision.
