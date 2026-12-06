# OPS-10 — Deploy to beta

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | ci |
| Status | Done |
| Depends on | OPS-07, OPS-08, OPS-09 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-10 |

## 1. Goal

A green CI run on `main` builds the image, pushes it to GHCR and deploys it to beta over SSH by itself; while the VPS
does not exist (W11), the image is still built and pushed and the deploy step is skipped with a notice.

## 2. API

—

## 3. Rules and acceptance criteria

- [x] `.github/workflows/deploy.yml`: after CI on `main`, build and push the image to GHCR (three tags kept), SSH to the
      forced `deploy.sh`; skipped with a notice while `VPS_HOST` is unset; a failed `/readyz` rolls back
- [x] Triggers: `workflow_run` of the CI workflow, `types: [completed]`, `branches: [main]`, run only when its
      `conclusion` is `success`; and `workflow_dispatch` with an optional `tag` input to redeploy an existing tag
      (DEPLOYMENT §11) (derived)
- [x] `concurrency: deploy-beta` with `cancel-in-progress: false` (a deploy is never cut in half) (derived)
- [x] Job `image` (`permissions: contents: read, packages: write`): checkout of `workflow_run.head_sha`; `docker login
      ghcr.io` with `GITHUB_TOKEN` on stdin; `docker build -f backend/Dockerfile .` with BuildKit inline cache from
      `…:main`; tags `sha-<7 hex>` and `main`; push both. No third-party action, only `actions/*` (OPS-09's rule)
      (derived, ADR 0017)
- [x] Clean-up: package versions beyond the newest three `sha-*` tags and untagged versions are deleted through the
      GitHub API (`gh api`, preinstalled on the runner); a refusal of the API is a warning, not a failure, and is noted
      in WAITING_ON_USER if it happens (derived)
- [x] Job `deploy` (needs `image`): a first step reads `VPS_HOST` from the secrets into an output; unset → the step
      writes `::notice::Deploy skipped: VPS_HOST is not set (WAITING_ON_USER W11)` and the run is green (derived)
- [x] With `VPS_HOST`: the key from `VPS_SSH_KEY` into a mode-600 file, `VPS_KNOWN_HOSTS` as the known-hosts file
      (`StrictHostKeyChecking yes`), `ssh deploy@$VPS_HOST sha-<7 hex>` (or the dispatch input); the forced `deploy.sh`
      (OPS-08) pulls, starts, waits for `/readyz` and rolls back on failure; its non-zero exit fails the job; the job
      summary names the deployed (or rolled-back-to) tag; key files removed in an `always()` step (derived, DEPLOYMENT
      §8)
- [x] Checks (plan §10). On this Mac: the YAML parse with `ruby` and a read-through against these criteria; nothing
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

`.github/workflows/deploy.yml`, only `actions/checkout@v4`. Triggers: `workflow_run` of `ci` (completed, `main`, run only
on `success`) and `workflow_dispatch` with an optional `tag`. `concurrency: deploy-beta`, `cancel-in-progress: false`.

- Job `image` (`packages: write`): checks out `head_sha`; `docker login ghcr.io` on stdin; `docker build -f
  backend/Dockerfile .` with `--cache-from …:main` (inline cache); pushes `sha-<7 hex>` and `main`; then deletes package
  versions beyond the newest three `sha-*` tags (keeping `main`) and untagged ones with `gh api` and `jq`; a refusal is a
  `::warning::`. The image name is the lower-cased repository name.
- Job `deploy` (needs `image`): the first step reads `VPS_HOST` into an output; unset → the notice `Deploy skipped:
  VPS_HOST is not set (WAITING_ON_USER W11)`, green run. Set → the tag (the input, else the built `sha-<7>`) is
  validated like `deploy.sh` does, the key goes into a mode-600 file, `StrictHostKeyChecking yes` with the pinned
  `VPS_KNOWN_HOSTS`, `ssh deploy@$VPS_HOST <tag>`; the exit code (0, 1, 2, 3 of OPS-08) becomes the job's, the summary
  names the tag, the outcome and "rolled back to" when `deploy.sh` printed it; the key files are removed in `always()`.

Deviations:

- A manual run with a `tag` skips the `image` job (nothing to build); without a `tag` it builds and deploys the selected
  ref. The `deploy` condition lets it run after a skipped `image` job but never after a failed one.
- Clean-up uses `/users/<owner>/packages/container/<name>/versions` (the owner is a user account, DEPLOYMENT §1); it needs
  the package linked to the repository, else it warns (W11 note).

Checks on this Mac: the YAML of every workflow parses with `ruby`; `sh -n` passes on the nine inline `run` scripts;
`actionlint` and `jq` are not installed, so the `jq` filter of the clean-up was read, not run. The first run on `main`
after the merge must show: `image` green with `ghcr.io/nguyenphamkhoi/edgefromzero-platform` `sha-<7>` and `main` pushed
(the first `docker pull …:main` may fail harmlessly), the clean-up green or a warning, `deploy` green with the notice
`Deploy skipped: VPS_HOST is not set`. The SSH path first runs after W4 and W11.

Verified on GitHub: run 47684384769 failed in the image's web stage (the corepack of `node:22.12.0` could not verify
pnpm; fixed in the Dockerfile with `corepack@0.31.0`); run 47684912533 green: image `sha-0f5d0b3` and `main` pushed,
clean-up green without warning, `deploy` green with the notice `Deploy skipped: VPS_HOST is not set (WAITING_ON_USER
W11)`.
