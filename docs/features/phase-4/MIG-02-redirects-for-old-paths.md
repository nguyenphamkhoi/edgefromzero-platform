# MIG-02 — Redirects for old paths

| | |
|---|---|
| Phase | 4 — Migration and launch |
| Module | deploy |
| Status | Done |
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

- [x] Every URL of the old site that the platform does not serve under the same path gets a redirect (`/sitemap-index.xml`, trailing-slash variants, `/rss.xml` kept); Pagefind assets (`/pagefind/*`) answer 410
- [x] The rules of §2, each block marked `# MIG-02` in the Caddyfile, placed before the trailing-slash matcher so every old path answers in exactly one hop (derived)
- [x] `deploy/prod/old-site-redirects.caddy`: one `redir <from> <to> 301` per line (absolute paths on the site, no host), a header comment with the format and the rule that each line comes from a comparison report (W18); empty of rules at first; imported by the Caddyfile (`import old-site-redirects.caddy`), mounted read-only next to the Caddyfile by `compose.prod.yml` and `deploy/compose.yml`'s `app` profile, copied by `deploy.sh` (derived)
- [x] `deploy/prod/test/check-old-paths.sh <base> [--insecure]` (curl) asserts every row of §2 with fixture paths and every line of the redirect file, exits non-zero on the first difference; run at the close against the local production compose and by MIG-05's `e2e` job (derived)
- [x] (hand-over from MIG-03) `compare-urls --expected-redirects deploy/prod/old-site-redirects.caddy` accepts an old URL whose `301` target is the one the file lists; a test in `scripts/compare-urls/` reads a sample file in the same format (derived)
- [x] `caddy validate` passes for the Caddyfile with the import (in `caddy:2.8.4-alpine`) (derived)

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

Built in one run (slice D). The real list of old URLs is W18: the redirect file ships without rules.

**Caddy.** One block marked `# MIG-02` in `deploy/prod/Caddyfile`, above the trailing-slash matcher: `import
old-site-redirects.caddy`; `/sitemap-<n>.xml` → `301 /sitemap.xml`; `/series`, `/series/`, `/series/index.html` and the
same for `/topics` → `301 /posts/`; `/posts/<n>`, `/posts/<n>/`, `/posts/<n>/index.html` → `301 /posts/?page=<n>`;
`<path>/index.html` → `301 <path>/` with the query kept (two matchers, as the trailing-slash rule does; `/api/*` and
`/media/*` excluded); `handle /pagefind/*` → `respond 410` (empty body). Caddy runs every `redir` before any `handle`
and sorts the `redir`s with a plain path (the reviewed lines, the index paths) before those with a `path_regexp`, which
keep their written order; so a reviewed line wins over every pattern, and the numbered pages and `index.html` paths
answer before the trailing-slash rule, each in one hop. `/sitemap-index.xml` (app `301`) and `/rss.xml` (app `200`)
are unchanged.

**Redirect file.** `deploy/prod/old-site-redirects.caddy`: a header comment with the format (`redir <from> <to> 301`, an
exact old path, a target path on this site, never a host), the rule that each line comes from a comparison report (W18)
and is reviewed like code, and the checks to run; no rule yet. Mounted read-only at `/etc/caddy/` by
`compose.prod.yml` and by `deploy/compose.yml`'s `app` profile; copied by `deploy.sh` with the other server files (the
image already ships all of `deploy/prod/`); DEPLOYMENT §1 and §7 name it.

**Check script.** `deploy/prod/test/check-old-paths.sh <base> [--insecure] [--redirects <file>]` (POSIX sh, curl):
first the redirect file's format (4 words, `301`, `<from>` one exact path without `*`, `?`, `#`, `{}`, `<to>` starting
with a single `/` without placeholders, no path listed twice; exit `1` naming the line), then 24 fixture rows of §2
(Pagefind `410` with an empty body, both sitemap parts and the index, `/rss.xml` `200`, `index.html` paths with and
without a query, the bare forms of a post, `/about`, a Series and a Topic, numbered pages, the six index paths) and
every line of the file; a redirect must answer exactly `301` to the expected path (an absolute `Location` on the base's
host counts as its path) and the target must answer `200` (one hop). Stops at the first difference (exit `1`); usage
error or unreadable file exit `2`. `--lint-only` checks only the file (no request).

**Tests.** `scripts/compare-urls/test/old-site-redirects.test.mjs` (8, run by CI's existing `node --test
'scripts/compare-urls/**/*.test.mjs'` step): the repository file and `old-site-redirects.sample.caddy` (three lines,
same format) parse for `compare-urls` and pass `--lint-only`; eleven invalid lines (a host or `//` target, a relative
target, a placeholder, a wildcard or query in `<from>`, `302`, a missing word, another directive, a duplicate) exit `1`
with the line named; (hand-over from MIG-03) `compare-urls.sh --expected-redirects` with the sample accepts the old
`/topics/risk/` whose `301` goes to the listed `/posts/` and refuses a `301` elsewhere, and the repository file is
accepted as input; whole runs of `check-old-paths.sh` against a local server answering as the Caddyfile does → exit `0`
with 27 paths; seven wrong answers (a `404` for Pagefind, a body with the `410`, a wrong target, a `302`, a `Location` on
another host, `/rss.xml` missing, a target that redirects again) → exit `1` naming the path; a listed line not served
→ `1`; usage errors `2`.

**Checks run.** `caddy validate` in `caddy:2.8.4-alpine` with the Caddyfile and the empty redirect file → "Valid
configuration" (no warning for the empty import). A live run of `caddy:2.8.4-alpine` with this Caddyfile, a self-signed
pair, a static SPA root and a stand-in `app` upstream (`/rss.xml` `200`, `/sitemap.xml` `200`, `/sitemap-index.xml`
`301` absolute): `check-old-paths.sh https://localhost:<port> --insecure` → 24/24 with the repository file and 27/27
with the sample mounted as `old-site-redirects.caddy` (under dash and bash); a line not served → exit `1`; with `Accept:
text/html` the numbered page, `index.html` and `/series/` still answer their `301` with the security headers;
`/api/x/index.html` reaches the app. `node --test 'scripts/compare-urls/**/*.test.mjs'` 47/47; `docker compose -f
deploy/compose.yml --profile app config -q` and the production file with `.env.example` → valid;
`check-env-example.sh` green; `deploy.sh --dry-run main` lists the file. No backend or frontend file changed.

**Deviations (decisions taken).**

1. "The trailing-slash matcher widened" (plan §2, decision 13) is met without changing that matcher: the MIG-02 rules
   above it answer the bare `/series`, `/topics` and `/posts/<n>` themselves, which is what keeps them to one hop; a
   wider `@noslash` would have added a second hop.
2. `/posts/<n>/index.html`, `/series/index.html` and `/topics/index.html` go straight to their final target, not
   through `<path>/` (one hop for every old file path).
3. The redirect file's rules are stricter than `compare-urls`' reader: a target with a host is refused by
   `check-old-paths.sh` (security §5, no open redirect), only `301` is accepted (not `permanent`), and a path listed
   twice is refused. `compare-urls` is unchanged.
4. The tests of `check-old-paths.sh` live in `scripts/compare-urls/test/` next to the hand-over test, so CI's existing
   step runs them without a change to `ci.yml` (which MIG-05 edits in the same wave).
5. `check-old-paths.sh` sends no `Accept: text/html`: the targets are then the SPA's `200` (or the app's XML), so the
   check also passes on a stack without the fixture posts (MIG-05's `e2e` job).

**Follow-ups.** W18 fills the redirect file (then `check-old-paths.sh` and the comparison with `--expected-redirects`).
A Post Slug made only of digits (allowed by `Slugs`) would be shadowed by the numbered-page rule at `/posts/<n>/`; the
content module could refuse such a Slug (not a launch blocker).
