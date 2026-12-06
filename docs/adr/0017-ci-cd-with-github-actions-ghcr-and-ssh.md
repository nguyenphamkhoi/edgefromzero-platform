# 0017. CI/CD: GitHub Actions builds, GHCR stores the image, deploy over SSH to a forced command

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-09, OPS-10

## Context

Every merge into `main` should reach beta without manual steps, and nothing on the VPS should be able to do more than it
needs. The repository is private: GitHub's free plan gives 2 000 Actions minutes a month and 500 MB of package storage.

## Decision

1. `ci.yml` on every push and pull request: backend `./mvnw -B clean verify` (Testcontainers on the runner's Docker) and
   `spotless:check`; frontend `pnpm install --frozen-lockfile`, `format:check`, `lint`, `typecheck`, `test`, `build` (with
   the bundle check); Playwright smoke tests against the app started from the built jar; a dependency audit
   (`pnpm audit --prod`, Maven dependency check is later).
2. `deploy.yml` on a push to `main` after `ci.yml` succeeded: build one multi-stage image (frontend build → backend jar →
   runtime with JRE 21, `tesseract-ocr`, the SPA files and `index.html`), tag `sha-<short>` and `main`, push to
   `ghcr.io/nguyenphamkhoi/edgefromzero-platform`, keep the last three tags, then `ssh deploy@<host> <tag>`.
3. On the VPS, the `deploy` user's `authorized_keys` entry for the CI key has
   `command="/opt/platform/deploy.sh",no-port-forwarding,no-pty`: it can only run `deploy.sh`, which pulls the tag, copies
   the SPA files into the `web` volume, runs `docker compose up -d`, waits for `/readyz`, and rolls back to the previous
   tag when it fails.
4. Secrets live only in the repository's Actions secrets (`VPS_HOST`, `VPS_SSH_KEY`, `VPS_KNOWN_HOSTS`) and in
   `/opt/platform/.env` on the VPS; GHCR uses the workflow's `GITHUB_TOKEN` to push and a read-only token on the VPS to
   pull. The deploy job is skipped, with a notice, while `VPS_HOST` is not set.

## Consequences

- A merge reaches beta in about 10 minutes; a failed start rolls back by itself.
- A stolen CI key can only redeploy an image from GHCR, not open a shell.
- The minutes budget allows about 60 full runs a month; the workflows cache Maven, pnpm and Docker layers.
