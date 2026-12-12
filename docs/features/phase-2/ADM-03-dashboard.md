# ADM-03 — Dashboard

| | |
|---|---|
| Phase | 2 — Community |
| Module | admin (+ identity, content, forum, notification facades, deploy, frontend) |
| Status | Done |
| Depends on | CMS-13, FRM-12, ADM-06 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, ADM-03 |

Slices: A admin · B identity `MemberStats`, forum `ForumStats`, notification `EmailStats`, content `PostStats` (CMS-13) · C frontend · D deploy

## 1. Goal

Staff open the admin area on one page that shows how the site is doing: Members, Posts, forum activity, email against the
Daily cap, Dead letters and the last backup and restore test.

## 2. API

| Method | Path | Access | Success | Errors (`code`) |
|---|---|---|---|---|
| GET | `/api/v1/admin/dashboard` | `DASHBOARD_VIEW` (Author, Moderator, Administrator), `mfa: true` | `200 {generatedAt, members: {total, newThisWeek}, posts: {published, inReview, scheduled, viewsLast7Days}, forum: {threadsLast7Days, repliesLast7Days, openReports \| null}, email: {sentToday, dailyLimit, failed} \| null, deadLetters: [{module, count}] \| null, backup: {status, at, detail} \| null, restoreTest: {status, at, detail} \| null}` | `403` |

`status` of `backup` and `restoreTest` is `ok`, `failed` or `unknown`. Controller method `readDashboard`.

## 3. Rules and acceptance criteria

- [x] Members (total, new this week), posts (published, in review, scheduled), forum (threads and replies in 7 days, open reports), email (sent today against the cap, failed), dead letters per module, last backup and restore test result; staff only
- [x] Definitions: members = accounts not `DELETED`, new = created in the last 7 days; posts by `status`, `viewsLast7Days` from `PostStats`; threads and replies = visible, not deleted, created in the last 7 days; open reports = `forum.reports` rows with `status = 'OPEN'`; `sentToday` = `daily_mail_count.sent` of the UTC day from the injected `Clock` (0 without a row), `dailyLimit` = `MAIL_DAILY_LIMIT`, `failed` = deliveries with `status = 'FAILED'`; dead letters = rows with `status = 'DEAD'` for each of the six modules, zeros included (derived)
- [x] Each figure is one query in the owning module behind a read-only facade (`identity.facade.MemberStats`, `forum.facade.ForumStats`, `notification.facade.EmailStats`, `content.facade.PostStats`); `admin` calls the facades and `common.event.DeadLetters`, never another schema (derived)
- [x] (hand-over from ADM-06) `deadLetters` comes from `DeadLetters.countByModule(DEAD)`; a planted dead letter in a schema raises that module's count by one
- [x] (hand-over from CMS-13) `viewsLast7Days` comes from the `PostStats` facade; a post viewed on two of the last seven days by distinct visitors counts as the daily totals say
- [x] Least privilege: `email`, `deadLetters`, `backup` and `restoreTest` are null unless the caller has `EMAIL_HEALTH`; `forum.openReports` is null unless the caller has `MODERATION_QUEUE`; the rest needs only `DASHBOARD_VIEW` (derived)
- [x] Backup and restore state (decision 32): the app reads the first line of `BACKUP_STATUS_FILE` and `RESTORE_STATUS_FILE` (`<ISO time> backup|restore <ok|failed> <detail>`); an absent, empty or unparsable file is `unknown` with `at` null, never an error; the files are read per request (derived)
- [x] `restore-test.sh` writes a status line to `RESTORE_STATUS_FILE` (default `/status/restore-status`) on success and on failure, in the format above (derived, OPS-11)
- [x] `deploy/prod/compose.prod.yml` mounts both status files into the app read-only and sets the two variables; `.env.example`, `docs/LOCAL_DEVELOPMENT.md` and `check-env-example.sh` agree; the deploy step creates a missing status file so Docker does not make a directory of it (derived)
- [x] Tests: each figure against planted rows (including the 7-day boundary with a fixed `Clock`); the gating per role (Author, Moderator, Administrator); `403` for a Member and for an Administrator without `mfa`; status-file parsing for ok, failed, absent, garbage; `restore-test.sh` writes the line (derived)

## 4. Data and events

No migration (prefix `V2026121220` unused), no event, no audit (read only). New facade interfaces and records, one per module,
as listed in the slices line; CMS-13 builds `PostStats`. Configuration: `BACKUP_STATUS_FILE` (exists, OPS-11),
`RESTORE_STATUS_FILE` (new), `platform.admin.*` property names bound to them; the mounts are the only deploy change.

## 5. Security

`DASHBOARD_VIEW` with `mfa: true`; sections beyond the basics need the permission of the page they link to. Only counts
and a status line leave the server: no email addresses, no member names, no file paths in `detail` beyond what the status
line holds (time, sizes, result). The status files are mounted read-only.

## 6. Frontend

`admin` chunk: `AdminHomePage` (`/admin`) shows `DashboardPage` for users with `DASHBOARD_VIEW`: cards Members, Posts,
Forum, Email (bar of sent against the cap), Dead letters (table per module), Backup and Restore test (green "ok", red
"failed", grey "unknown", amber when older than 26 hours); cards the API leaves null are not drawn; each count links to its
page (in review → `/admin/review`, open reports → `/admin/moderation`, failed email and dead letters →
`/admin/email-health`, `viewsLast7Days` → `/admin/posts`); refetch on focus and every 60 s. The "Overview" menu item shows for
`DASHBOARD_VIEW`.

## 7. Result

Slices A (admin), B (facades), C (frontend) and D (deploy) done. No migration, no event, no audit.

- B identity: `identity.facade.MemberStats.counts()` → `MemberCounts(total, newThisWeek)`, one statement over
  `identity.users` (`status <> 'DELETED'`; new = `created_at` from `now - 7 days` to `now` by the `Clock`, both
  included), `JdbcMemberStats` in `identity.directory.infrastructure`, `DASHBOARD_VIEW`.
- B forum: `forum.facade.ForumStats.lastSevenDays()` → `ForumCounts(threads, replies)`, one count each over
  `forum.threads` and `forum.replies` (`status = 'VISIBLE'`, `deleted_at IS NULL`, same window; a Reply counts by its
  own status), `JdbcForumStats` in `forum.stats.infrastructure`, `DASHBOARD_VIEW`; `openReports()` → one count of
  `forum.reports` rows with `status = 'OPEN'` (FRM-12), `MODERATION_QUEUE`.
- B notification: `notification.facade.EmailStats.counts()` → `EmailCounts(sentToday, dailyLimit, failed)`,
  `ReadEmailStats` (`EMAIL_HEALTH`): `EmailDeliveries.sentOn(day)` for the UTC day of the `Clock` (0 without a row;
  `sentToday()` now calls it), `count(FAILED, null)`, the cap from `platform.mail.daily-limit` (`MAIL_DAILY_LIMIT`).
  `content.facade.PostStats` (CMS-13) is reused: `viewsLast7Days` = `views(today - 6, today)`, UTC days.
- A admin: `admin.dashboard` — `DashboardController.readDashboard` (`GET /api/v1/admin/dashboard`), `ReadDashboard`
  (`@PreAuthorize DASHBOARD_VIEW`, read-only transaction; a token carries staff permissions only with `mfa: true`, so
  an Administrator without it gets `403 MFA_REQUIRED`), body `DashboardView` (nested records prefixed `Dashboard…` so
  the OpenAPI schema names stay unique). The controller passes whether the caller holds `EMAIL_HEALTH`; without it
  `email`, `deadLetters`, `backup` and `restoreTest` are null and neither `EmailStats` nor `DeadLetters` is called.
  It passes the same way whether the caller holds `MODERATION_QUEUE`: only then is `ForumStats.openReports()` called
  and `forum.openReports` set (Moderator, Administrator); otherwise it is null (Author).
  `deadLetters` is `DeadLetters.countByModule(DEAD)` as `[{module, count}]`, the six modules with zeros.
  `StatusFiles` reads the first line (at most 1024 characters) of `platform.admin.backup-status-file`
  (`BACKUP_STATUS_FILE`, default `/status/backup-status`) and `platform.admin.restore-status-file`
  (`RESTORE_STATUS_FILE`, default `/status/restore-status`) on every request; domain `StatusLine.parse(line, kind)`
  turns `<ISO time> backup|restore <ok|failed> <detail>` into `{status, at, detail}` (detail cut to 200 characters);
  absent file, directory, empty, garbage, bad time, wrong kind word or result → `unknown` with `at` and `detail` null.
- Tests: `StatusLineTest` (7: ok, failed, no detail, absent/empty/blank, garbage, wrong kind word, long detail),
  `StatusFilesTest` (6: both files, absent, empty, directory, rewritten file read again, huge line),
  `ReadDashboardTest` (4: sections and open Reports hidden without `EMAIL_HEALTH` and `MODERATION_QUEUE`, open
  Reports shown with `MODERATION_QUEUE`, the other sections shown with `EMAIL_HEALTH`, the seven UTC days of views),
  `DashboardIT` (6: Administrator sees every section with the six modules, `unknown` backup and open reports;
  Moderator sees open reports and gets null email, Dead letters, backup and restore test; Author gets all of these and
  open reports null; `403` for a Member and `403 MFA_REQUIRED` for an
  Administrator without `mfa`; a planted Dead letter in `forum` raises only that count by one), `MemberStatsIT` (3),
  `ForumStatsIT` (5, two for open Reports: two `OPEN` rows count, an `UPHELD` and a `DISMISSED` one do not; denied
  with `DASHBOARD_VIEW` alone), `EmailStatsIT` (5): each figure against planted rows with a fixed `Clock` in 2099 (the window's
  both ends and one second outside, hidden, pending, deleted rows; the UTC day boundary of `sentToday`), compared as
  before/after deltas, plus the permission check of each facade bean. The `viewsLast7Days` hand-over test stays
  CMS-13's `PostViewsIT.postStats_withDashboardView_countsAndViewsInRange`.
- Open reports: wired after FRM-12 merged (`forum.reports`); the earlier deviation (always null) is closed.
- D deploy: `restore-test.sh` writes its status line on success and failure (`restore-status-test.sh`);
  `compose.prod.yml` mounts both status files read-only and sets the two variables, `deploy.sh` creates a missing
  status file, `check-env-example.sh` passes.
- C frontend: `features/admin/dashboard` (admin chunk) — `useDashboard` (`dashboardKeys`, refetch on window focus and
  every 60 s), `DashboardPage` (heading "Overview"; cards Members, Posts, Forum, Email with a progress bar of
  `sentToday` against `dailyLimit` and the failed count, Dead letters as a table captioned "Dead letters per module",
  Backup and Restore test), `jobTone` (green `ok`, red `failed`, grey `unknown`, amber when `at` is more than 26 hours
  before the browser's time of the last fetch). A card the API leaves null is not drawn, and Open reports only when
  not null. Each count with a page links to it (in review → `/admin/review`, views → `/admin/posts`, open reports →
  `/admin/moderation`, failed email and dead letters → `/admin/email-health`), as a link only for a member who holds
  that page's permission (`POST_PUBLISH`, `POST_WRITE`, `MODERATION_QUEUE`, `EMAIL_HEALTH`), plain text otherwise.
  `AdminHomePage` shows it inside `<Can perm="DASHBOARD_VIEW">` and keeps the plain "Administration" heading for
  others; the "Overview" menu item needs `DASHBOARD_VIEW`. Times show in the member's profile time zone. Tests:
  `DashboardPage.test.tsx` (7: full response, null sections, ok/failed, stale/unknown with a fixed time, links,
  unlinked counts without the permission, no fetch without `DASHBOARD_VIEW`), `jobStatus.test.ts` (4),
  `AdminLayout.test.tsx` (2: menu item gated). The open-reports link target `/admin/moderation` now exists (FRM-12's
  `ModerationQueuePage` in the admin route group); the link shows only when `openReports` is not null.
