---
name: research
description: Investigate a question against high-trust primary sources in a background agent and save the cited findings as a Markdown note in docs/research/.
argument-hint: <the question>
disable-model-invocation: true
---

Spin up a **background agent** to do the research, so you keep working while it reads.

Its job:

1. Investigate the question against **primary sources** (official documentation, specifications and RFCs, source code,
   first-party APIs, the release notes of the exact version in `backend/pom.xml` or `frontend/package.json`), not a
   secondary write-up of them. Follow every claim back to the source that owns it.
2. Write the findings to a single Markdown file in English, citing each claim's source, ending with "What this means for
   the platform" (the options and trade-offs for the decision at hand).
3. Save it as `docs/research/<yyyy-MM-dd>-<kebab-case-topic>.md`. On first use, create the folder and add it to the document
   list in `docs/README.md`. Like every document in `docs/`, it never names the coding assistant.

When the research feeds a decision, link the note from where the decision is recorded (the phase plan §3, the spec, or the
ADR's Context). Tell the user the path when the agent finishes.
