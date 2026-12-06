# edgefromzero-platform

The EdgeFromZero platform: a blog, a community forum and a private trading journal. One Spring Boot modular monolith
(`backend/`), one React single-page application (`frontend/`), deployed with Docker Compose on one VPS behind Cloudflare.

Status: planned, no application code yet. Start with [docs/FEATURES.md](docs/FEATURES.md) (phase overview) and
[docs/WAITING_ON_USER.md](docs/WAITING_ON_USER.md).

| Document | What it holds |
|---|---|
| [docs/README.md](docs/README.md) | Index of every document and decision record |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules, stack, auth flow, frontend, deployment, cost |
| [docs/FEATURES.md](docs/FEATURES.md) | Features, acceptance criteria and the four phases |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | VPS and Cloudflare runbook |

## Set up a clone

1. Git, Node.js (the git hooks are Node scripts), Java 21, a Docker runtime; `corepack enable` for pnpm.
2. Install the git hooks once: `sh "$(git ls-files '*setup-local.sh')"`. They check every commit message (conventional
   commits) and staged change, and refuse force pushes; `sh "$(git ls-files '*setup-local.sh')" check` prints
   `local setup OK`.
3. Commit identity for this repository:
   `git config user.name nguyenphamkhoi` and
   `git config user.email 143402638+nguyenphamkhoi@users.noreply.github.com`.
4. Local development: `docs/LOCAL_DEVELOPMENT.md` (written by Phase 1).

The repository is private. Never commit `.env`, keys or certificates.
