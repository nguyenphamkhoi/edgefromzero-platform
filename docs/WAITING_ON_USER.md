# Waiting on the owner

> What only the owner can do: things that need money, an account, a secret, a tool on the machine, or an approval of a
> library or service. Every phase run keeps working without them (a fake or local adapter, or the check recorded as not
> run) and adds its own rows here. Mark a row `Done (yyyy-MM-dd)` when finished; the next phase run reads this file first.

## Now (before or during Phases 1 and 2)

| # | What | Why, and what is blocked meanwhile | What to do | Status |
|---|---|---|---|---|
| W1 | Install the GitHub CLI and log in | `gh` is not installed on this Mac, so the private GitHub repository was **not created** and nothing is pushed. Phases merge into the local `main` until then; CI and deploys cannot run | Install `gh` (`https://cli.github.com`, the macOS package; Homebrew is not installed either), `gh auth login` as `nguyenphamkhoi`, then from the repository root: `gh repo create nguyenphamkhoi/edgefromzero-platform --private --source . --remote origin --push --description "EdgeFromZero platform: blog, forum and trading journal"`. Check it is **private** (`gh repo view --json visibility`). Actions are on by default for a new repository: Settings → Actions → General must allow all actions | Done (2026-12-06): `gh` 2.106.1 in `~/.local/bin`, repository created private, `main` pushed, Actions enabled (all actions allowed) |
| W2 | A machine with Docker for the checks, the close and the merge | No Docker on the home Mac, by choice (too heavy). There a phase builds and pushes `feat/phase-<n>/build`, and features whose integration tests could not run are `Done (unverified: Testcontainers)`. Nothing reaches `main` until they are verified | On the work machine, once: `gh auth login`; `gh repo clone nguyenphamkhoi/edgefromzero-platform`; in it set `git config user.name` and `user.email`, run `sh "$(git ls-files '*setup-local.sh')"`; install Docker (`docker info` must answer), JDK 21 and Node 22 (`corepack enable`). Then `/build-phase <n>` there: it fetches the branch, re-verifies, closes and merges. Before going back to the Mac: let the run push, then `git pull` on the Mac | Done for Phase 1 (2026-12-10): the work machine (Windows 11, Docker Desktop, JDK 21, Node 22, `gh`) verified every feature, ran the close and the checks; the same steps apply to each later phase |
| W3 | (Optional) `tesseract` on this Mac | Only to try the chart reader locally (Phase 3); the app image has it anyway | Skip, or install from `https://github.com/tesseract-ocr/tesseract` | Optional |
| W4 | Rent the VPS | Beta cannot go live (OPS-08) | DEPLOYMENT.md §3–§5: Hetzner CX22 (about 5 USD a month), firewall, hardening, Docker; then §7 steps 1 and 5 (copy the files, `sh deploy.sh main`) | Open |
| W5 | Cloudflare: Origin CA certificate and the `beta` records | Caddy has no certificate; beta has no DNS name | DEPLOYMENT.md §6 steps 1–3 and §7 step 1 (`certs/origin.pem`, `origin.key`); put the certificate and key on the VPS only (never in the repository) | Open |
| W6 | Cloudflare R2 bucket and token, backup passphrase | Backups (OPS-11) are only tested locally | DEPLOYMENT.md §6 step 4; generate `BACKUP_PASSPHRASE` and keep a copy in your password manager | Open |
| W7 | Resend account, domain verification, API key | No real email: locally Mailpit catches everything. Note: the static blog uses **Kit** for its list, not Resend, so a Resend account may not exist yet | DEPLOYMENT.md §6 step 5 | Open |
| W8 | Google OAuth client | The Google button is hidden (`GET /api/v1/public/auth/providers` lists only configured providers); the local fake provider is used | Google Cloud console → a project → OAuth consent screen (external, app name EdgeFromZero) → Credentials → OAuth client (web): redirect URI `https://beta.edgefromzero.com/api/v1/auth/oauth/google/callback` (add the apex one at the cut-over) → `OAUTH_GOOGLE_CLIENT_ID`, `OAUTH_GOOGLE_CLIENT_SECRET` into the VPS `.env` | Open |
| W9 | GitHub OAuth app | The GitHub button is hidden. A GitHub account without a verified primary email cannot sign in (the app reads `/user/emails`; scopes `read:user user:email`) | GitHub → Settings → Developer settings → OAuth Apps → New: callback `https://beta.edgefromzero.com/api/v1/auth/oauth/github/callback` → `OAUTH_GITHUB_CLIENT_ID`, `OAUTH_GITHUB_CLIENT_SECRET` into the VPS `.env` | Open |
| W10 | Choose the bootstrap Administrator's email | The first account (invitation by email) | Put it into `BOOTSTRAP_ADMIN_EMAIL` in the VPS `.env` (DEPLOYMENT.md §7 step 2, `deploy/prod/.env.example`); set up TOTP at the first login and keep the recovery codes | Open |
| W11 | Deploy secrets and the GHCR pull token | The SSH step of `deploy.yml` is skipped (image still pushed) until they exist; if the first run warns that the package clean-up was refused, link the package to the repository (package settings, Manage Actions access: Write) | DEPLOYMENT.md §7 step 4 (GHCR) and §8 (CI key, forced command, three secrets) | Open, after W1 and W4 |
| W12 | May a green CI run on the phase branch verify `Done (unverified: Testcontainers)` features? | CI runs every Testcontainers test on GitHub's runners (with Docker) for each push of `feat/phase-<n>/build`. If a green run counted as verification, a phase could close and merge from the home Mac without the work machine. Meanwhile only the work machine verifies (Phase 1 plan, decision 4): a green run is recorded as evidence, the status does not change. Note from the Phase 1 close: the last three pushes of the phase branch had a **red** run (a full `clean verify` ran out of PostgreSQL connections; fixed in the test base class), so a run also shows what a Mac without Docker cannot | Answer yes or no here. Yes: the closing step accepts the CI run of the last push as the Testcontainers check (Docker-only checks such as the image build and the restore test still need the work machine). No: nothing changes | Question |
| W13 | Production `TOTP_ENCRYPTION_KEY` | The beta and production start refuses to run without it; losing it locks every member with TOTP out | `openssl rand -base64 32` into the VPS `.env` (`deploy/prod/.env.example`) and a copy in the password manager; never regenerate it while members have TOTP (their secrets would be unreadable). IDN-09 | Open |
| W14 | Deleting the account of a banned member | A deletion requested by a member who is then banned would erase the ban and free the email, so the person could register again clean. Meanwhile the deletion job skips an account under an active ban until the ban ends or is lifted (IDN-13 review fix); a permanently banned member's data and email stay until a moderator lifts the ban | Answer here: keep it (ban wins), or delete anyway and keep a list of banned email hashes (needs an ADR and a privacy-policy line) | Question |
| W15 | The text of the About, Privacy policy and Terms pages | Phase 2 (CMS-18) seeds the three site pages at `/about/`, `/privacy/`, `/terms/` with a one-line placeholder; the privacy policy must be real before launch (MIG-05). It should say what the platform keeps: account data, forum posts kept under "Deleted member" after a deletion, the private journal, newsletter subscriptions, the daily view hash (no raw IP), emails sent through Resend | Write the three texts in the admin area (`/admin/pages`) or hand them over to be pasted; the About page may reuse the old site's text | Open |

| W16 | A real MT5 history report of your demo account (HTML, and the CSV you keep, if any) | Phase 3 (JRN-03) builds the importer from MT5's documented "Positions" layout and synthetic fixtures; a real report checks the header names, the number and time formats and the "Account:" line of your terminal's build. Meanwhile the importer refuses an unknown layout and names the missing header | In MT5 (English interface): History tab → right-click → Report → HTML, for a period with a few closed trades. Before handing it over, replace the login number and name in the file with made-up ones (the importer only hashes the login); put it at `backend/src/test/resources/journal/mt5-real-report.html` or send it, and tell which broker server it comes from (for its UTC offset) | Open |

### Secrets phase 1 needs, and where each goes

None of them is ever committed or added by a phase run.

| Secret | Where | Used by |
|---|---|---|
| `VPS_HOST`, `VPS_SSH_KEY` (the CI deploy key, forced command), `VPS_KNOWN_HOSTS` | GitHub → Actions secrets | `deploy.yml` (SSH to the VPS) |
| GHCR push | Nothing to add: the workflow's `GITHUB_TOKEN` with `packages: write` | `deploy.yml` (push the image) |
| GHCR pull | A fine-grained token with *read packages*, used once in `docker login` on the VPS | `deploy.sh` (pull the image) |
| Resend: `MAIL_USERNAME=resend`, `MAIL_PASSWORD=<API key>` | VPS `/opt/platform/.env` | The app (email) and the restore-test mail |
| R2: `R2_ENDPOINT`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `R2_BUCKET`, and `BACKUP_PASSPHRASE` | VPS `.env` (+ the passphrase in your password manager) | The backup image |
| `POSTGRES_PASSWORD`, `TOTP_ENCRYPTION_KEY`, `JWT_ACTIVE_KID` (+ the key file in the `keys` volume) | VPS `.env` | The app |
| OAuth client ids and secrets (W8, W9) | VPS `.env` | The app |
| Cloudflare Origin CA certificate and key | VPS `/opt/platform/certs/` | Caddy |

The backups and the deployment do not need any of the VPS secrets inside GitHub: only the three `VPS_*` values go there.

## Approvals of libraries and services (any time; until then the option without them is built)

| # | What | Used for | Meanwhile | Status |
|---|---|---|---|---|
| A1 | A syntax-highlighting library (for example `lowlight` with TipTap's code block, or `shiki` at render time) | CMS-17: coloured code in posts, like the old site | Code blocks are monospace with a copy button, no colours | Question |
| A2 | A QR-code library (for example `qrcode` on the frontend) | IDN-18: scan the TOTP secret | Base32 secret and an `otpauth://` link | Question |
| A3 | A chart library (for example `@ant-design/charts`) | Journal analytics charts | Small SVG charts written in the project | Question |
| A4 | Cloudflare Turnstile on the platform's forms (the blog already has a site key) | OPS-15: captcha on register, subscribe, forum posts | Honeypot, rate limits and trust levels; the `CaptchaVerifier` port is a no-op | Question |
| A5 | A vision AI reader for chart images (cost per image) | JRN-18: better reading than OCR | Local OCR with `tesseract`; values only pre-fill | Question |
| A6 | An uptime monitor (UptimeRobot free, or Cloudflare health checks) | OPS-13: an alert when beta is down | No outside alert; the monthly restore test mail and the dashboard | Question |
| A7 | `@hookform/resolvers` (the maintained bridge between react-hook-form and zod) | IDN-01 and every later form: validation with the zod schemas | A small local resolver, `frontend/src/shared/forms/zodResolver.ts` | Question |

## Later phases

| # | What | Phase | What to do | Status |
|---|---|---|---|---|
| L1 | Kit subscriber export, and the number of subscribers | 4 (MIG-04) | Kit → Subscribers → export CSV (all states); upload it in the admin. If the list is larger than about 1 000, decide whether a newsletter may take several days at Resend's free 100 emails a day, or pay for Resend Pro (about 20 USD a month) | Open |
| L2 | The DNS cut-over | 4 (MIG-06) | DEPLOYMENT.md §10, about one hour, when the URL comparison is green; rollback in 5 minutes | Open |
| L3 | Add the apex callback URLs to the Google and GitHub OAuth clients | 4 (MIG-06) | `https://edgefromzero.com/api/v1/auth/oauth/<provider>/callback` | Open |
| L4 | Close the Kit account | After the first platform newsletter | Kit → account settings; the static site's subscribe function stops with the cut-over anyway | Open |
| L5 | HSTS in Cloudflare | 30 days after the cut-over | SSL/TLS → Edge certificates → HSTS | Open |
