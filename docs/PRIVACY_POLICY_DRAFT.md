# Privacy policy — draft for the owner

Status: **draft** (MIG-05, Phase 4 decision 22; WAITING_ON_USER W15). Written from what the code does at Phase 4, with no
promise beyond it. The owner checks it, fills the bracketed parts, and saves the final text at `/admin/pages/privacy`;
until then `deploy/prod/test/check-launch.sh` reports the placeholder. Everything below the line is the proposed page text.

---

# Privacy policy

Last updated: [date of publication]

EdgeFromZero ([site address]) is a blog, a community forum and a private trading journal run by [owner's name], who is
responsible for the personal data described here. Questions and requests: [contact email address].

## What we keep and why

**Your account.** Your email address, display name, handle, password (stored only as a one-way hash), and, if you add
them, a bio, a website link, a time zone and an avatar image. If you sign in with Google or GitHub, we keep the link to
that account (the provider's account id and the email it gave us). If you turn on two-factor authentication, we keep
its secret encrypted and the recovery codes as one-way hashes. We need these to run your account.

**Sessions and devices.** For each device you log in with, we keep the browser's user agent, the IP address and when the
session was last used, so you can see and end your sessions in your account settings. A session ends when you log out,
when you end it there, or 30 days after it was last used; ended sessions are deleted within a day. A cookie holds your
session token; it is used only for logging in and is not readable by scripts on the page. We use no advertising or
tracking cookies.

**Security records.** To stop password guessing, we count failed logins per address and per email for 15 minutes.
Actions by staff and some account actions (a role change, a ban, a deletion) are written to an audit log with the time
and the IP address; the audit log is kept for 2 years.

**Forum posts.** Your threads, replies, reactions and reports are shown with your handle and display name. Reports you
send are seen only by Moderators. If you delete your account, your forum posts stay visible under "Deleted member", so
discussions keep making sense, and your profile is removed.

**Your trading journal.** Trades, notes, plans, reviews, screenshots and imported broker reports are private: only you
can see them, staff included. A trade you choose to share is published in the forum without money amounts, sizes or
prices, and you can unshare it. The journal is deleted with your account and is part of your data export.

**Newsletter.** If you subscribe, we keep your email address and its status. A subscription starts only after you
confirm it from the email we send; every newsletter and notification email has a one-click unsubscribe link that needs
no login. If you were subscribed to the old site's newsletter, your subscription was carried over with the same status.

**Notifications and emails.** We keep your in-site notifications for 180 days and a record of each email sent to you for
90 days. Emails are sent through Resend, our email provider, which receives your email address and the message.

**Reading statistics.** To count views of a post once per visitor per day, we keep a hash of the IP address, the browser
and the day; the IP address itself is never stored, and the hashes are folded into daily totals. If you are logged in,
we remember which lessons of a series you have read.

## Where the data is and who sees it

The site runs on a server rented from [hosting provider, country] behind Cloudflare, which passes every request on and
protects the site from attacks. Emails go through Resend. Images of the forum and the blog are stored on the same
server. We do not sell or share your data with anyone else.

## Backups

The database, the uploaded files and the site's keys are backed up every night, encrypted, to Cloudflare R2 storage.
Daily backups are kept for 14 days and one backup per month for 6 months; after that they are deleted. Data you delete
disappears from the backups when the last backup that holds it expires.

## Your rights

- **See and take your data:** request an export in your account settings; you get an email with a link to a ZIP file
  of everything we keep about you (account, posts, journal with its images, subscriptions, notifications), valid for 24
  hours. One export per 24 hours.
- **Correct it:** change your profile, email address and password in your account settings.
- **Delete your account:** request it in your account settings. The deletion runs after 7 days, during which logging in
  cancels it. It then deletes your account, journal, uploaded files, notifications and subscriptions, and keeps your
  forum posts under "Deleted member" as described above.
- **Stop emails:** use the unsubscribe link in any email, or the notification settings of your account.
- **Ask or complain:** write to [contact email address]. [If the owner's country requires it: the name of the data
  protection authority you may complain to.]

## Changes

When this policy changes, the new version is published on this page with a new date.
