---
name: domain-modeling
description: Build and sharpen the EdgeFromZero platform's domain model. Use when discussing business terminology (posts, series, threads, trades, setups, mistakes), writing or editing docs/GLOSSARY.md, recording or editing an ADR, or when a plan or feature introduces a new business term.
---

# Domain Modeling

Actively build and sharpen the project's domain model as you design. This is the *active* discipline: challenging terms,
inventing edge-case scenarios, and writing the glossary and decisions down the moment they crystallise. (Merely *reading*
`docs/GLOSSARY.md` for vocabulary is not this skill: that's a one-line habit any skill can do. This skill is for when you're
changing the model, not just consuming it.)

## Files

```
docs/
├── GLOSSARY.md      ← the ubiquitous language, one section per module (bounded context)
└── adr/             ← decisions, template and rules in docs/adr/README.md
```

The platform is one modular monolith with one bounded context per module (`docs/ARCHITECTURE.md` §3): Identity, Content,
Forum, Journal, Notification, Admin. They share **one** `docs/GLOSSARY.md` with a section per module, because the same word
can mean different things in two modules (a "Post" in Content is a blog article; a forum message is a "Reply"); the glossary
says so explicitly. Use the format in [GLOSSARY-FORMAT.md](GLOSSARY-FORMAT.md).

Create the glossary lazily: when the first term is resolved. When you create it, add it to the document list in
`docs/README.md`. Like every document in `docs/`, it is written in English.

## During the session

### Challenge against the glossary

When a term conflicts with the existing language in `docs/GLOSSARY.md`, call it out immediately. "Your glossary defines
'Trade' as one position from entry to last exit, but you seem to mean one MT5 deal. Which is it?"

### Sharpen fuzzy language

When a term is vague or overloaded, propose a precise canonical term. "You're saying 'user': do you mean the Account that
logs in, or the Member as the forum shows them (display name, trust level)?"

### Discuss concrete scenarios

Stress-test relationships with specific scenarios that probe edge cases: a Trade closed in three partial exits, a Trade
imported twice from overlapping MT5 reports, a Post unpublished after its Discussion thread got replies, a Series lesson
moved to another position, a Member banned while a Reply of theirs is in the moderation queue.

### Cross-reference with code and documents

When something is stated about how it works, check whether `docs/FEATURES.md`, `docs/ARCHITECTURE.md`, `docs/DATABASE.md`
and the code agree. If you find a contradiction, surface it.

### Update docs/GLOSSARY.md inline

When a term is resolved, update `docs/GLOSSARY.md` right there. Don't batch these up: capture them as they happen.

`docs/GLOSSARY.md` should be totally devoid of implementation details (no tables, classes, endpoints). It is a glossary and
nothing else.

### ADRs

This repository's rule decides when an ADR is required: `docs/adr/README.md` (a new library or infrastructure, a new module,
a change to communication, security or data conventions). Use its template exactly, and add the ADR to the ADR table in
`docs/README.md` and to the right section of `docs/ARCHITECTURE.md`.

For any other decision that comes up while modeling, offer an ADR only when all three are true:

1. **Hard to reverse**: the cost of changing your mind later is meaningful
2. **Surprising without context**: a future reader will wonder "why did they do it this way?"
3. **The result of a real trade-off**: there were genuine alternatives and you picked one for specific reasons

If any of the three is missing, skip the ADR: record the decision where it belongs (the phase plan §3, the spec).
