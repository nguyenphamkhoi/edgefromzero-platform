# EdgeFromZero platform

Exception for this repository only (the user's decision): this file and the `.claude/` folder (skills, hooks and
`settings.json`) are committed. `.claude/settings.local.json` stays local (`.gitignore`). The rest of the no-Claude-trace
rule still applies: no Claude or Anthropic mention in commit messages, branch names, PR texts, the repository description,
code, configs outside `.claude/`, or `docs/`, and no attribution trailers. No other file is exempt: the no-trace hook
(`.claude/hooks/no-trace.mjs`) skips only `CLAUDE.md` and `.claude/`.

One Spring Boot modular monolith with a React frontend: a blog, a community forum and a private trading journal. Start
with `docs/FEATURES.md` (phase overview) and `docs/WAITING_ON_USER.md`.

Working style: work without asking. Every phase runs in lite mode with one command, `/build-phase <n>`
(`docs/features/README.md` §7): one branch `feat/phase-<n>/build`, one fresh sub-agent per feature slice, decisions taken
and recorded (phase plan §3, or an ADR), close and merge into `main` when every check is green, then push `main`. Stop only
for what needs the user's money, an account or a secret: build it behind an interface with a fake or local adapter, add a
row to `docs/WAITING_ON_USER.md`, and continue. No library or outside service beyond `docs/ARCHITECTURE.md` §2 without
asking (it goes into `docs/WAITING_ON_USER.md` as a question; meanwhile take the option that needs none).

Tokens and hours cost money, so keep runs small: never resume an old sub-agent, run builds in the background and read only
the summary lines, keep the state of a long run in the phase plan (§10 Orchestrator notes). Sub-agents run on the cheaper
model set in `.claude/settings.json` (`CLAUDE_CODE_SUBAGENT_MODEL`); dispatch the `Plan` agent and the review agents of
`two-axis-review` with the model `opus`, since a plan or a review must be exact.

Content rules carried over from the static blog (they bind the code, the import and every seed):

- No source credits in posts: no credit line, "adapted from", reference list or "according to X".
- Drafts are never public: every public query, the sitemap, RSS and search filter on published posts.
- A published slug never changes; a change needs a redirect row first.
- YouTube loads only on click (thumbnail first, iframe after the click).
- No images of public figures.

How the user wants you to work, kept here so every machine has it: @.claude/working-notes.md
All project rules live in `docs/` so every contributor shares them:

@docs/CODING_RULES.md
