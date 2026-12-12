# MIG-02 — Redirects for old paths

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | deploy |
| Status | Planned |
| Depends on | MIG-03 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 4, MIG-02 |

Slices: D deploy (one slice). Migration prefix `V2026121402` (no migration). Decision 13 of the
[phase plan](README.md).

## 1. Goal

A reader or crawler that follows any address of the old site lands on the same content on the platform: paths the
platform serves differently answer one `301`, Pagefind's files answer `410 Gone`.

## 2. API

No endpoint. Caddy rules in `deploy/prod/Caddyfile`:

| Request | Answer |
|---|---|
| `/pagefind/*` | `410` (empty body) |
| `/sitemap-0.xml` (and any `/sitemap-<n>.xml`) | `301 /sitemap.xml` |
| `/sitemap-index.xml` | `301 /sitemap.xml` (exists, app) |
| `/rss.xml` | `200` (exists, app) |
| `<path>/index.html` | `301 <path>/` (the query kept) |
| `/posts/<digits>/` and `/posts/<digits>` | `301 /posts/?page=<digits>` |
| `/series`, `/series/`, `/topics`, `/topics/` | `301 /posts/` |
| each line of `old-site-redirects.caddy` | its `301` |

## 3. Rules and acceptance criteria

- [ ] Every URL of the old site that the platform does not serve under the same path gets a redirect (`/sitemap-index.xml`, trailing-slash variants, `/rss.xml` kept); Pagefind assets (`/pagefind/*`) answer 410
- [ ] The rules of §2, each block marked `# MIG-02` in the Caddyfile, placed before the trailing-slash matcher so every old path answers in exactly one hop (derived)
- [ ] `deploy/prod/old-site-redirects.caddy`: one `redir <from> <to> 301` per line (absolute paths on the site, no host), a header comment with the format and the rule that each line comes from a comparison report (W18); empty of rules at first; imported by the Caddyfile (`import old-site-redirects.caddy`), mounted read-only next to the Caddyfile by `compose.prod.yml` and `deploy/compose.yml`'s `app` profile, copied by `deploy.sh` (derived)
- [ ] `deploy/prod/test/check-old-paths.sh <base> [--insecure]` (curl) asserts every row of §2 with fixture paths and every line of the redirect file, exits non-zero on the first difference; run at the close against the local production compose and by MIG-05's `e2e` job (derived)
- [ ] (hand-over from MIG-03) `compare-urls --expected-redirects deploy/prod/old-site-redirects.caddy` accepts an old URL whose `301` target is the one the file lists; a test in `scripts/compare-urls/` reads a sample file in the same format (derived)
- [ ] `caddy validate` passes for the Caddyfile with the import (in `caddy:2.8.4-alpine`) (derived)

## 4. Data and events

None. Files: `deploy/prod/Caddyfile`, `deploy/prod/old-site-redirects.caddy`, `deploy/prod/compose.prod.yml`,
`deploy/compose.yml`, `deploy/prod/deploy.sh`, `deploy/prod/test/check-old-paths.sh`; DEPLOYMENT.md §7 (the new file in
the server folder), LOCAL_DEVELOPMENT.md (the check).

## 5. Security

Redirect targets are paths on the same site only (no open redirect); the file is reviewed in the repository like code.
No new header or exposure.

## 6. Frontend

—

## 7. Result

Filled when built.
