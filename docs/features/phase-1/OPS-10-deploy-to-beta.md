# OPS-10 — Deploy to beta

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | ci |
| Status | Planned |
| Depends on | OPS-07, OPS-08, OPS-09 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-10 |

## 1. Goal

A green CI run on `main` builds the image, pushes it to GHCR and deploys it to beta over SSH by itself; while the VPS
does not exist (W11), the image is still built and pushed and the deploy step is skipped with a notice.

## 2. API

—

## 3. Rules and acceptance criteria

- [ ] `.github/workflows/deploy.yml`: after CI on `main`, build and push the image to GHCR (three tags kept), SSH to the
      forced `deploy.sh`; skipped with a notice while `VPS_HOST` is unset; a failed `/readyz` rolls back
- [ ] Triggers: `workflow_run` of the CI workflow, `types: [completed]`, `branches: [main]`, run only when its
      `conclusion` is `success`; and `workflow_dispatch` with an optional `tag` input to redeploy an existing tag
      (DEPLOYMENT §11) (derived)
- [ ] `concurrency: deploy-beta` with `cancel-in-progress: false` (a deploy is never cut in half) (derived)
- [ ] Job `image` (`permissions: contents: read, packages: write`): checkout of `workflow_run.head_sha`; `docker login
      ghcr.io` with `GITHUB_TOKEN` on stdin; `docker build -f backend/Dockerfile .` with BuildKit inline cache from
      `…:main`; tags `sha-<7 hex>` and `main`; push both. No third-party action, only `actions/*` (OPS-09's rule)
      (derived, ADR 0017)
- [ ] Clean-up: package versions beyond the newest three `sha-*` tags and untagged versions are deleted through the
      GitHub API (`gh api`, preinstalled on the runner); a refusal of the API is a warning, not a failure, and is noted
      in WAITING_ON_USER if it happens (derived)
- [ ] Job `deploy` (needs `image`): a first step reads `VPS_HOST` from the secrets into an output; unset → the step
      writes `::notice::Deploy skipped: VPS_HOST is not set (WAITING_ON_USER W11)` and the run is green (derived)
- [ ] With `VPS_HOST`: the key from `VPS_SSH_KEY` into a mode-600 file, `VPS_KNOWN_HOSTS` as the known-hosts file
      (`StrictHostKeyChecking yes`), `ssh deploy@$VPS_HOST sha-<7 hex>` (or the dispatch input); the forced `deploy.sh`
      (OPS-08) pulls, starts, waits for `/readyz` and rolls back on failure; its non-zero exit fails the job; the job
      summary names the deployed (or rolled-back-to) tag; key files removed in an `always()` step (derived, DEPLOYMENT
      §8)
- [ ] Checks (plan §10). On this Mac: the YAML parse with `ruby` and a read-through against these criteria; nothing
      needs Docker. The first real run is the merge into `main` at the close (plan §6 step 16: image pushed, deploy
      skipped with its notice); the SSH path is first run after W4 and W11 (derived)

## 4. Data and events

—

## 5. Security

Least permissions per job (`packages: write` only where the image is pushed); the deploy job uses three secrets and
nothing else, never echoes them; the CI key can only run `deploy.sh` (forced command); the host key is pinned, never
accepted on first use.

## 6. Frontend

—

## 7. Result
