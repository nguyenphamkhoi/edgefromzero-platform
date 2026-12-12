# Documentation

## Read first

| Document | What it holds |
|---|---|
| [FEATURES.md](FEATURES.md) | The backlog: every feature with its ID, acceptance criteria and phase; the phase overview and its status |
| [WAITING_ON_USER.md](WAITING_ON_USER.md) | What only the owner can do (money, accounts, secrets, tools, approvals) |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Modules and boundaries, stack, events, auth flow, frontend, files, deployment, jobs, monthly cost |
| [CODING_RULES.md](CODING_RULES.md) | The rules every change follows |
| [features/README.md](features/README.md) | How a phase is planned, built, closed and merged; the templates |

## Reference

| Document | What it holds |
|---|---|
| [DATABASE.md](DATABASE.md) | Conventions and the tables of each schema (identity, notification email and the audit log built in Phase 1; the rest first draft) |
| [DEPLOYMENT.md](DEPLOYMENT.md) | The VPS and Cloudflare runbook: setup, CI/CD, backups, restores, the cut-over, operations |
| [adr/](adr/README.md) | Architecture decision records |
| [LOCAL_DEVELOPMENT.md](LOCAL_DEVELOPMENT.md) | Running the platform on a developer machine: compose, commands, ports, variables |
| [GLOSSARY.md](GLOSSARY.md) | The business terms of each module (the ubiquitous language) |

## Architecture decision records

| ADR | Decision |
|---|---|
| [0001](adr/0001-one-modular-monolith-with-six-modules.md) | One modular monolith with six modules, one schema each, boundaries tested by ArchUnit |
| [0002](adr/0002-stack-carried-over-from-edumng.md) | The technology stack is carried over from EduMng |
| [0003](adr/0003-dropped-infrastructure.md) | No RabbitMQ, Redis, Azure Blob, tracing export, API gateway or Kubernetes |
| [0004](adr/0004-in-process-events-through-a-transactional-outbox.md) | Events are delivered in-process from a transactional outbox |
| [0005](adr/0005-tokens-issued-in-house-with-rs256.md) | Access tokens are JWT RS256 issued in-house; signing keys are mounted PEM files |
| [0006](adr/0006-sessions-and-rate-limits-in-postgresql.md) | Sessions, single-use tokens and attempt limits in PostgreSQL; request limits in memory |
| [0007](adr/0007-oauth-login-through-spring-security-with-a-local-fake-provider.md) | OAuth login with Google and GitHub through Spring Security's OAuth2 client, with a local fake provider |
| [0008](adr/0008-totp-two-factor-for-staff-without-a-library.md) | Two-factor authentication for staff with TOTP, written on the JDK |
| [0009](adr/0009-rich-text-with-tiptap-and-a-jsoup-allowlist.md) | Rich text: TipTap in the browser, a jsoup allowlist on the server, YouTube as a placeholder |
| [0010](adr/0010-local-disk-file-storage-and-re-encoded-images.md) | File storage port with a local-disk adapter; every image re-encoded to strip metadata |
| [0011](adr/0011-email-over-resend-smtp-with-templates-in-the-database.md) | Email over SMTP (Resend in production, Mailpit locally), Thymeleaf templates stored in the database |
| [0012](adr/0012-anti-spam-rate-limit-honeypot-captcha-port-and-link-limits.md) | Anti-spam: rate limits, a honeypot, a captcha port, trust levels and link limits for new members |
| [0013](adr/0013-spa-without-ssr-with-open-graph-injection.md) | A React SPA for every page, served statically; Open Graph tags injected into index.html for shared URLs |
| [0014](adr/0014-sitemap-rss-and-robots-served-from-the-database.md) | sitemap.xml, RSS and robots.txt are served by the app from the database |
| [0015](adr/0015-search-with-postgresql-full-text-search.md) | Search with PostgreSQL full-text search |
| [0016](adr/0016-one-vps-with-docker-compose-behind-cloudflare.md) | One VPS with Docker Compose behind Cloudflare (Full strict, Origin CA, 443 open to Cloudflare only) |
| [0017](adr/0017-ci-cd-with-github-actions-ghcr-and-ssh.md) | CI/CD: GitHub Actions builds, GHCR stores the image, deploy over SSH to a forced command |
| [0018](adr/0018-nightly-backups-to-cloudflare-r2.md) | Nightly encrypted backups to Cloudflare R2, with a monthly restore test |
| [0019](adr/0019-chart-image-reader-port-with-local-ocr.md) | Chart image reader: a port, local OCR with the tesseract CLI by default; values only pre-fill the form |
| [0020](adr/0020-giscus-discussions-are-not-imported.md) | Giscus discussions are not imported; every old post gets a fresh forum thread |
| [0021](adr/0021-the-static-blog-stays-live-until-the-cut-over.md) | The static blog stays live and untouched until the cut-over; it remains the rollback |
| [0022](adr/0022-posts-imported-from-the-static-site-html.md) | Posts are imported from the static site's built HTML and the MDX frontmatter, without a Markdown library |
| [0023](adr/0023-newsletter-in-the-platform-subscribers-imported-from-kit.md) | The newsletter moves into the platform; subscribers are imported from a Kit export |
| [0024](adr/0024-mt5-report-import-and-journal-privacy.md) | MT5 report import with jsoup and the JDK; the journal is private and leaves only anonymised |
| [0025](adr/0025-account-email-events-carry-the-recipient-and-are-sensitive.md) | Account-email events carry the recipient's address and are sensitive |
| [0026](adr/0026-single-use-link-tokens-travel-in-the-url-fragment.md) | Single-use link tokens travel in the URL fragment and are POSTed, so they never reach a log or a `Referer` |
| [0027](adr/0027-a-deleted-account-is-anonymised-not-removed.md) | A deleted account is anonymised after a 7-day grace period; its id stays valid in other modules |
| [0028](adr/0028-a-ban-is-a-sanction-row-never-a-user-status.md) | A ban is a sanction row, never a user status |
| [0029](adr/0029-personal-data-exporters-in-every-modules-facade.md) | Personal-data exporters: one interface in `common`, implemented in each module's facade |
| [0030](adr/0030-one-click-unsubscribe-tokens-in-the-url-path.md) | One-click unsubscribe tokens travel in the URL path and are not single-use (an exception to 0026) |
| [0031](adr/0031-notifications-producers-name-recipients-addresses-through-identity.md) | Notifications: the producing module names the recipients; notification reads their addresses through an identity facade |
| [0032](adr/0032-a-shared-trade-is-rendered-by-the-journal-and-posted-as-is.md) | A shared trade is rendered by the journal at share time and posted by the forum as-is; unshare and account deletion hide the thread |
| [0033](adr/0033-the-post-import-is-a-bundle-uploaded-post-by-post-from-the-admin-area.md) | The post import is a bundle built by a script and uploaded post by post from the admin area; the Source hash covers the converted content |
| [0034](adr/0034-head-tags-for-every-public-page-of-the-old-sitemap.md) | Server-written head tags (title, description, Open Graph, canonical) for every public page of the old sitemap |
