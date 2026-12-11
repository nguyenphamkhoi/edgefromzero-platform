# ADM-03 — Dashboard

| | |
|---|---|
| Phase | 2 — Community |
| Module | admin (+ identity, content, forum, notification facades, deploy, frontend) |
| Status | Planned |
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

- [ ] Members (total, new this week), posts (published, in review, scheduled), forum (threads and replies in 7 days, open reports), email (sent today against the cap, failed), dead letters per module, last backup and restore test result; staff only
- [ ] Definitions: members = accounts not `DELETED`, new = created in the last 7 days; posts by `status`, `viewsLast7Days` from `PostStats`; threads and replies = visible, not deleted, created in the last 7 days; open reports = `forum.reports` rows with `status = 'OPEN'`; `sentToday` = `daily_mail_count.sent` of the UTC day from the injected `Clock` (0 without a row), `dailyLimit` = `MAIL_DAILY_LIMIT`, `failed` = deliveries with `status = 'FAILED'`; dead letters = rows with `status = 'DEAD'` for each of the six modules, zeros included (derived)
- [ ] Each figure is one query in the owning module behind a read-only facade (`identity.facade.MemberStats`, `forum.facade.ForumStats`, `notification.facade.EmailStats`, `content.facade.PostStats`); `admin` calls the facades and `common.event.DeadLetters`, never another schema (derived)
- [ ] (hand-over from ADM-06) `deadLetters` comes from `DeadLetters.countByModule(DEAD)`; a planted dead letter in a schema raises that module's count by one
- [ ] (hand-over from CMS-13) `viewsLast7Days` comes from the `PostStats` facade; a post viewed on two of the last seven days by distinct visitors counts as the daily totals say
- [ ] Least privilege: `email`, `deadLetters`, `backup` and `restoreTest` are null unless the caller has `EMAIL_HEALTH`; `forum.openReports` is null unless the caller has `MODERATION_QUEUE`; the rest needs only `DASHBOARD_VIEW` (derived)
- [ ] Backup and restore state (decision 32): the app reads the first line of `BACKUP_STATUS_FILE` and `RESTORE_STATUS_FILE` (`<ISO time> backup|restore <ok|failed> <detail>`); an absent, empty or unparsable file is `unknown` with `at` null, never an error; the files are read per request (derived)
- [ ] `restore-test.sh` writes a status line to `RESTORE_STATUS_FILE` (default `/status/restore-status`) on success and on failure, in the format above (derived, OPS-11)
- [ ] `deploy/prod/compose.prod.yml` mounts both status files into the app read-only and sets the two variables; `.env.example`, `docs/LOCAL_DEVELOPMENT.md` and `check-env-example.sh` agree; the deploy step creates a missing status file so Docker does not make a directory of it (derived)
- [ ] Tests: each figure against planted rows (including the 7-day boundary with a fixed `Clock`); the gating per role (Author, Moderator, Administrator); `403` for a Member and for an Administrator without `mfa`; status-file parsing for ok, failed, absent, garbage; `restore-test.sh` writes the line (derived)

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
