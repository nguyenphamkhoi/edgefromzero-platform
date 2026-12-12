# Glossary

The ubiquitous language of the EdgeFromZero platform: one section per module (bounded context). A term used in several
modules is defined in each, and the definitions say how they differ. Phase 1 defined Identity, Notification and Admin;
Phase 2 adds Content and Forum; Phase 3 adds Journal; Phase 4 adds the migration terms (Old site, Import bundle,
Source hash, Kit import, URL comparison, Cut-over).

## Relationships between modules

- **Identity → Notification**: every Account email is sent in answer to an Identity event that carries the recipient's
  address
- **Every module → Admin**: each sensitive action becomes an Audit entry
- **Identity → every module**: a Data export collects each module's part; an Account deletion makes each module delete
  or anonymise its part
- **Identity → Forum**: the forum enforces a Mute and the limits of a Member's Trust level
- **Forum → Identity**: Trust levels are computed from a Member's forum activity
- **Content → Forum**: every published Post has one Discussion thread, locked while the Post is unpublished
- **Forum → Notification**: the forum names who is told of a Reply, a Mention, an Accepted answer or a Report decision;
  Notification decides how, by each Member's Preferences
- **Content → Notification**: new Posts feed Digests and can become a Newsletter issue
- **Admin → every module**: Site settings (Trust-level thresholds, forum limits, registration open) are read by the
  modules they govern
- **Journal → Forum**: a Shared trade becomes a Thread in the System category "Trade reviews", written by the journal and
  posted unchanged; unsharing hides it. Nothing else of the Journal leaves it
- **Journal → Notification**: a Rule alert and a ready Weekly review become in-app Notifications
- **Content → Journal**: a Review may link a published Post as its lesson
- **Identity → Journal**: the Journal reads the Member's time zone; an Account deletion deletes the whole Journal

## Identity

**Account**:
What a person signs in with: an email address, a password and/or Linked logins, Roles and an Account status.
_Avoid_: User, login, profile

**Member**:
A person with an Account, as the rest of the platform shows them (Display name, Handle, avatar, Trust level); Staff are
Members too.
_Avoid_: User, customer, subscriber

**Guest**:
A visitor who is not logged in.
_Avoid_: Anonymous user, visitor

**Handle**:
A Member's unique public name (3–20 lower-case letters, digits or underscores), used in profile addresses and mentions;
changeable once per 30 days (the old Handle is free at once, with no redirect). A Member's profile is shown by Handle at
`/members/<handle>`; its bio is plain text.
_Avoid_: Username, nickname, slug

**Reserved handle**:
A Handle nobody may take (`admin`, `api`, `me`, `login` …) because it would collide with a route, a system name or
impersonate Staff; the list is in code.
_Avoid_: Blocked name, banned username

**Common password**:
A password found in the shipped list of the 10 000 most used passwords; refused at registration and whenever a password is
set, compared in lower case.
_Avoid_: Weak password (too broad), blacklisted password

**Display name**:
The name shown next to a Member's content; free text, not unique.
_Avoid_: Full name, real name

**Account status**:
Where an Account stands: Pending verification (may log in, may not post or use the journal), Active, Deletion scheduled,
Deleted. A Ban is not a status; it is a Sanction.
_Avoid_: State "banned", "disabled"

**Email verification**:
Proof that the Member owns the address, given by opening a Single-use link.
_Avoid_: Activation, confirmation

**Single-use link**:
A link with a random secret emailed to a Member, valid once and for a limited time (verification, password reset, email
change, Invitation, Data export download).
_Avoid_: Magic link, token URL

**Honeypot**:
A form field hidden from people that only bots fill; a filled one is answered as a success and nothing is stored or sent.
_Avoid_: Trap field

**Role**:
One of Member, Author, Moderator, Administrator; every Account holds Member, and any of the others can be added.
_Avoid_: Group, rank

**Staff**:
Accounts holding Author, Moderator or Administrator; they must use Two-factor authentication.
_Avoid_: Admins (for all Staff), team

**Administrator**:
The Role that runs the site: Members and their Roles, Bans, settings, the Audit log. There is always at least one.
_Avoid_: Superuser, owner, root

**Permission**:
One named thing an Account may do (assign roles, ban a Member, read the Audit log); Roles grant Permissions, and the
platform checks Permissions, never Roles.
_Avoid_: Right, privilege, scope

**Staff permission**:
A Permission that is not Member-level (everything except taking part in the forum and using the journal). It is in an
access token only after the second factor passed; Member-level Permissions need a verified email.
_Avoid_: Admin right

**Last Administrator**:
The only live Account holding the Administrator Role; its Role cannot be removed.
_Avoid_: Sole admin

**Bootstrap Administrator**:
The first Administrator, created at start-up from a configured email address and sent an Invitation.
_Avoid_: Root account, seed admin

**Invitation**:
An email with a Single-use link (7 days) to set the password of an Account created for someone.
_Avoid_: Welcome email, sign-up link

**Trust level**:
A Member's standing in the forum, 0 (new) to 3 (regular), recomputed every night from their forum activity; higher
levels unlock links, images and videos and raise posting limits. Level 3 is only given by an Administrator.
_Avoid_: Rank, karma, reputation

**Locked trust level**:
A Trust level an Administrator fixed by hand; the nightly recomputation leaves it alone.
_Avoid_: Manual level, override

**Sanction**:
A Staff measure against a Member, a Ban or a Mute, active until its end (if any) or until it is lifted.
_Avoid_: Penalty, punishment

**Ban**:
A Sanction by an Administrator, until a date or forever, with a reason: the Member can no longer log in and every
Session ends.
_Avoid_: Block, suspension, lock

**Mute**:
A Sanction by a Moderator, until a date, with a reason: the Member keeps reading but cannot post in the forum.
_Avoid_: Silence, timeout

**Active sanction**:
A Sanction that is not lifted and has not run out: no end date, or an end date in the future. It is the only source of whether a Member is banned or muted; an expired Ban needs no job.
_Avoid_: Current ban, ban status

**Lift**:
To end a Sanction early (unban, unmute); the Sanction stays on record with the time and the account that lifted it.
_Avoid_: Remove, delete, revoke

**Session**:
One logged-in browser or device of an Account, from login until logout, revocation or 30 days without use; a Member can
list and end their Sessions.
_Avoid_: Refresh-token family (its technical form), device, login

**Token reuse**:
A refresh token that was already exchanged is shown again more than 10 seconds later (a second tab within 10 seconds is a
race, not reuse). The platform treats it as theft: the Session ends and the event is audited as `session.token-reused`.
_Avoid_: Replay, token theft

**Linked login**:
A Google or GitHub identity attached to an Account, so the Member can log in through that provider.
_Avoid_: Social login, OAuth account, connection

**Fake provider**:
The local stand-in for Google and GitHub, served by the application itself, that lets a developer or a test pick one of three test identities; it exists only with `OAUTH_FAKE_ENABLED=true` and only on a localhost URL.
_Avoid_: Mock login, test login

**Signing key**:
The RSA key pair with which Identity signs Access tokens, named by a key id (kid); `ACTIVE` signs, `RETIRING` (a rotated
key) is still accepted until its last token expired, `RETIRED` is gone. Its public half is published as a JWKS.
_Avoid_: Secret, certificate, JWT key

**Two-factor authentication**:
A 6-digit code from an authenticator app asked after the password (or after a Linked login); required for Staff,
optional for Members.
_Avoid_: 2FA code, OTP, MFA (in text for people)

**MFA ticket**:
A single-use token (5 minutes) that a password login gives instead of a session when the account has Two-factor authentication; it is exchanged with a code or a Recovery code for the session.
_Avoid_: Login token, 2FA token

**Recovery code**:
One of ten single-use codes shown once when Two-factor authentication is set up, accepted instead of a code when the app
is lost.
_Avoid_: Backup code

**Data export**:
A ZIP file of everything the platform holds about a Member, built on their request (at most once per 24 hours) and
downloaded once through a Single-use link.
_Avoid_: Takeout, download my data, GDPR export

**Account deletion**:
A Member's own request to delete their Account: the Account waits out the Grace period, then is anonymised.
_Avoid_: Account closure, deactivation

**Grace period**:
The 7 days between an Account deletion request and its execution; a login during them cancels the deletion.
_Avoid_: Cooling-off period, retention

**Deleted member**:
What remains of a deleted Account: its id and the Display name "Deleted member", kept so that forum posts stay readable.
_Avoid_: Ghost, anonymous

## Content

**Post**:
One blog article written by an Author and published by an Administrator; it has a Kind, at least one Topic and a Slug.
_Avoid_: Article (that is one Kind), entry, page, forum post

**Kind**:
What sort of Post it is: an Article, Show notes (the companion of a video) or a Gotcha.
_Avoid_: Type, category (a Category is a forum term)

**Gotcha**:
A Post about one error message; its Error text is quoted verbatim and is its title in the Gotchas list.
_Avoid_: Bug post, error post

**Error text**:
The exact error message a Gotcha is about.
_Avoid_: Error string, message

**Excerpt**:
The 50–160 character summary of a Post, shown in lists, previews and search results.
_Avoid_: Summary, description, teaser

**Snippet**:
The passage of a Post's body or a Thread's first post that a search result shows, with the words that matched the query
highlighted; it is plain text, never markup.
_Avoid_: Excerpt (the Author's fixed summary), headline, preview

**Cover**:
The image shown at the head of a Post and in share previews; it always has alt text.
_Avoid_: Hero image, thumbnail

**Post image**:
An image an Author uploads (or pastes) for a Post's body or Cover, stored re-encoded under `public/content/` and served at
`/media/content/…`. Post images are public by design; one that no Post, Cover or Revision uses for 7 days is swept.
_Avoid_: Attachment, asset, media file

**Repo tag**:
The git tag of the trading repository that a Post's code belongs to.
_Avoid_: Commit, version, repoRef (in text for people)

**Display title**:
The title lists and the Post page show: the Error text of a Gotcha, the title of every other Post.
_Avoid_: Heading, headline

**Reading time**:
The minutes a Post takes to read: the words of its plain text divided by 220, rounded, at least one.
_Avoid_: Read time, duration

**Topic**:
A subject a Post is filed under; its address comes from its name, and two names with one address are one Topic.
Every Post has one to five.
_Avoid_: Tag (a Tag is a forum term), category

**Series**:
An ordered set of Posts, ongoing or completed, read as Lessons in order.
_Avoid_: Course, playlist, collection

**Lesson**:
A Post in its place within a Series ("lesson 3 of 8"); a Post is a Lesson of at most one Series.
_Avoid_: Chapter, part, episode

**Slug**:
The part of a Post's address made from its title; it follows the title until the first publication and never changes
by itself after that.
_Avoid_: URL, permalink, path

**Rich text**:
The formatted body of a Post (and of a forum post): HTML kept only after the server's sanitizer allowed it, with a
YouTube placeholder (loaded on click) and Callouts as its only special blocks.
_Avoid_: Markdown, content, HTML (in text for people)

**Callout**:
A highlighted note, warning or tip block inside Rich text.
_Avoid_: Admonition, alert, box

**Redirect**:
A rule that sends an old address to a new one; a published Post's Slug changes only together with a Redirect.
_Avoid_: Alias, forward

**Share preview**:
The card a social network or chat app shows for a shared Post or Thread link: title, description and image, read from
the Open Graph tags the server writes into the SPA's `index.html` (OPS-12). Only published Posts and visible Threads get
one.
_Avoid_: Link card, OG card, preview tag

**Publishing workflow**:
The states a Post moves through: Draft, In review, Scheduled, Published, Unpublished; an Author submits, an
Administrator approves (now or at a time), sends back with a Review comment, or unpublishes.
_Avoid_: Approval flow, pipeline

**Draft**:
A Post not yet public: being written, sent back, or never published. Drafts never appear in any public answer.
_Avoid_: Unpublished (that is a Post taken down after publication), private post

**Review comment**:
What an Administrator writes when sending a Post back to its Author.
_Avoid_: Feedback, rejection note

**Revision**:
A saved copy of a Post's title, Excerpt and body, taken at each submit and each edit of a published Post; a Revision can
be restored as a new change.
_Avoid_: Version, history entry, snapshot

**Preview link**:
A link that shows one Revision of a Draft to anyone holding it, for 7 days, hidden from search engines.
_Avoid_: Share link, draft link

**View**:
One reader reading one Post on one day; a reader is recognised for that day only, never stored as an address.
_Avoid_: Hit, page view, impression

**Visitor hash**:
How a reader is recognised for one day: a one-way hash of that day's random salt, the day, the reader's address and
browser, which cannot be recomputed once the day's salt is deleted.
_Avoid_: Visitor id, fingerprint

**Reading progress**:
Which Posts a Member has read to the end (or marked read), shown against each Series.
_Avoid_: Completion, history

**Site page**:
One of the fixed pages an Administrator edits: About, Privacy policy, Terms.
_Avoid_: Static page, CMS page

**Discussion thread** (Content's view):
The forum Thread where readers discuss a Post; the Post page shows its latest Replies.
_Avoid_: Comments, comment section

**Old site**:
The static blog at `edgefromzero.com` before the Cut-over (an Astro site on Cloudflare Pages, repository
`edgefromzero.dev`); the source of the imported Posts and Series and of the URLs the platform must keep.
_Avoid_: Legacy site, old blog (in documents), static site (in the UI)

**Import bundle**:
The folder `scripts/import-blog.sh` builds from the Old site's repository: one `bundle.json` with each Post's
frontmatter, built page and image list, the Series, and the original image files. An Administrator uploads it on
`/admin/import/posts`, Post by Post, dry run first.
_Avoid_: Export, dump, archive

**Source hash**:
The fingerprint of what an import made of an Old site Post (its fields, converted body and images); an import whose
Source hash equals the stored one changes nothing.
_Avoid_: Checksum, version

## Forum

**Category**:
A section of the forum with its own rules: who may start Threads (everyone or Staff) and whether it is a Q&A category.
_Avoid_: Board, forum, subforum, topic (a Topic is a blog term)

**System category**:
A Category the platform itself needs and that cannot be deleted: "Blog discussions" and "Trade reviews" (the Threads of
Shared trades, Phase 3).
_Avoid_: Built-in category, default category

**Q&A category**:
A Category whose Threads are questions that can get an Accepted answer.
_Avoid_: Help forum, questions board

**Tag**:
A label from a list kept by Moderators; a Thread has up to three. Its Slug is made from its first name and stays when
it is renamed.
_Avoid_: Topic (a blog term), label, keyword

**Thread**:
A conversation in one Category: a title, a First post and its Replies, addressed by its number.
_Avoid_: Topic, post, discussion (except a Discussion thread)

**First post**:
The opening message of a Thread, written with its title.
_Avoid_: Original post, OP, question

**Reply**:
A message in a Thread after the First post, answering the Thread or another Reply.
_Avoid_: Comment, answer (except an Accepted answer), post

**Forum post**:
The First post of a Thread or a Reply, when a rule applies to both (edits, Reactions, Reports, Mentions).
_Avoid_: Post alone (a Post is a blog article), message

**Thread view count**:
How many times a Thread's page was opened, bots left out and nothing de-duplicated; it sorts lists and is not a
statistic.
_Avoid_: View (a blog term), hits, impressions

**Unanswered**:
A Thread with no Reply yet, or a Thread in a Q&A category without an Accepted answer; one of the Thread list's tabs.
_Avoid_: Open, unsolved (except for Q&A), new

**Top**:
The Thread list's tab that orders Threads by the Reactions their Forum posts received in a period (the last week by
default, or month, year, all time), measured by when each Reaction was put.
_Avoid_: Popular, trending, hot

**Discussion thread**:
The Thread created once for each published blog Post, in the "Blog discussions" Category; it belongs to the site, and
it is locked while its Post is unpublished.
_Avoid_: Comments, comment thread

**Quote**:
A part of another Forum post copied into a Reply, with its author and a link back; stored as a Quote block
(`blockquote[data-quote]`, at most 1 000 characters).
_Avoid_: Citation, excerpt (an Excerpt is a blog term)

**Mention**:
A Member's Handle written with `@` in a Forum post; it links to their profile and tells them.
_Avoid_: Tag, ping

**Reaction**:
One of five fixed signs a Member puts on someone else's Forum post, at most one of each kind.
_Avoid_: Like, vote, emoji

**Accepted answer**:
The one Reply that the Thread's author (or a Moderator) marks as solving the question of a Q&A Thread; the Thread is
then Solved.
_Avoid_: Best answer, solution

**Solved**:
A Q&A Thread that has an Accepted answer.
_Avoid_: Closed, resolved, answered

**Pinned**:
A Thread kept at the top of its Category, or of every list.
_Avoid_: Sticky, featured

**Locked**:
A Thread that takes no new Replies but stays readable.
_Avoid_: Closed, archived, frozen

**Hidden**:
A Forum post taken out of public view by a Moderator or by Reports until a Moderator decides; it can be restored.
_Avoid_: Deleted, removed, censored

**Pending approval**:
A Forum post that waits for a Moderator before anyone else sees it (a new Member's post with a link).
_Avoid_: Held, queued, unapproved

**Edit window**:
The 24 hours after posting during which an author may edit their own Forum post; Moderators may always edit.
_Avoid_: Grace period (an Identity term), edit time

**Edit history**:
The earlier versions of a Forum post edited more than five minutes after it was posted, shown to its author and
Moderators; the post shows "edited".
_Avoid_: Revisions (a blog term), changelog

**Watch level**:
How much a Member hears about a Thread or Category: Watching (told of every Reply), Normal (told only of what names
them, such as a Mention) or Muted (told nothing about it). Not to be confused with a Mute, which is a Sanction.
_Avoid_: Subscription level, follow, notification setting

**Auto-watch**:
A Member's setting that sets Watching on every Thread they start or reply to.
_Avoid_: Auto-follow, auto-subscribe

**Unread**:
The Replies of a Thread after the last one a Member has read; lists show how many.
_Avoid_: New posts, unseen

**Read position**:
The number of the last Reply of a Thread a Member has read (0 = only the first post), sent by the Thread page as the
Member scrolls; it only moves forward. A Thread's author starts at 0, and their own Reply moves them on only when they had
read everything before it.
_Avoid_: Bookmark, last seen, read marker

**Visit data**:
The part of a Member's Forum activity that reading feeds: days visited, Reading minutes and the last day seen (UTC), from
the Thread page's "seen" ping; personal data, never shown publicly.
_Avoid_: Stats, analytics, tracking

**Reading minute**:
A minute counted in a Member's Visit data, at most one per 60 seconds, however many Thread pages they have open.
_Avoid_: Time on site, session time

**Report**:
A Member's request that Moderators look at a Forum post or a Member, with a reason (spam, abuse, off-topic, other); a
Member has at most one open Report per target.
_Avoid_: Flag, complaint

**Moderation queue**:
The list of what waits for a Moderator: open Reports and Forum posts pending approval.
_Avoid_: Review queue (a blog term), mod list, inbox

**Report decision**:
A Moderator's outcome for a reported target, which closes all its open Reports: dismiss, hide, delete, mute the author,
optionally with a Ban request; the reporters are told.
_Avoid_: Verdict, resolution, ruling

**Ban request**:
A Moderator's proposal to the Administrators to Ban a Member; only an Administrator can Ban.
_Avoid_: Ban (by a Moderator), escalation

**Forum activity**:
What a Member has done in the forum (Threads, Replies, Reactions received, Accepted answers, days visited, reading
time); the counts of posts are shown on their profile, and all of it, with the Reports upheld against them, is used for
Trust levels. Hidden, pending and deleted posts and the posts of a hidden Thread do not count.
_Avoid_: Stats, karma, reputation

**Reactions received**:
The Reactions other Members put on a Member's visible Forum posts; one of the counts of their Forum activity.
_Avoid_: Likes, karma, score

**Link limit**:
The most links a Forum post may hold at the author's Trust level.
_Avoid_: URL quota, spam filter

## Journal

The Journal is private: only its owner reads or changes it, Staff included; it leaves the module only through the
owner's own requests, their Data export and a Shared trade.

**Journal**:
A Member's private record of their trading: Trading accounts, Instruments, Setups, Trades with their Plans, Screenshots
and Reviews, Mistakes, Imports, Weekly reviews and Rule alerts.
_Avoid_: Diary, log, trade log

**Trading account**:
One broker account the Member journals (name, broker, platform, demo or live, currency, Server UTC offset, starting
balance); archived rather than deleted once it has Trades.
_Avoid_: Account (an Identity term), broker account, portfolio

**Server UTC offset**:
How far the broker server's clock is from UTC, in minutes; an Import subtracts it from the report's times.
_Avoid_: Time zone (a Member's), broker time

**Instrument**:
What a Trade is in (XAUUSD, EURUSD …), with the contract size, tick size, tick value (in the account currency) and digits
used to compute results; each Member has their own list, started from a default list.
_Avoid_: Symbol (the Instrument's name), market, asset, pair

**Trade**:
One position in one Instrument on one Trading account, from its plan to its last Exit, in one of the states Planned,
Open, Closed or Cancelled.
_Avoid_: Order, deal, position (MT5's word, used only for the Position id)

**Planned trade**:
A Trade not entered yet: its planned entry, stop-loss, take-profit and size. It becomes Open when entered or Cancelled.
_Avoid_: Idea, setup (a Setup is a playbook entry), pending order

**Exit**:
One closing of part or all of a Trade's size at a time and price; a Trade is Closed when its Exits add up to its size.
_Avoid_: Fill, close, partial

**Initial stop-loss**:
The stop-loss at entry, the base of the Initial risk and the R-multiple; the Final stop-loss is where it stood at the end.
_Avoid_: SL (in prose), risk level

**Gross result**, **Net result**:
The sum of the Exits' results in the account currency; the Net result adds commission and swap.
_Avoid_: P&L, profit (one is either sign)

**Initial risk**:
What the Trade stood to lose at the Initial stop-loss, in the account currency.
_Avoid_: Risk amount, exposure

**R-multiple**:
The Trade's price move in units of its initial stop distance (entry to Initial stop-loss), weighted by Exit size: +2R
gained twice the distance risked. Absent without an Initial stop-loss.
_Avoid_: R:R, risk-reward (a planned ratio), return

**Trade tag**:
A short lower-case label (`[a-z0-9-]`, at most 10 per Trade) the owner puts on a Trade to filter by it, such as
`london` or `news`; the journal's pages call them "Tags".
_Avoid_: Tag alone in code and documents (a forum Tag is something else), label, category

**Trade filter**:
The one set of conditions every Trade list and figure of the journal is chosen by: accounts, Instrument, Setup, status,
one Trade tag and a date range on the entry time (a Planned trade's creation time).
_Avoid_: Query, search

**Formula guard**:
The CSV export's protection against spreadsheet formula injection: a cell that starts with `=`, `+`, `-`, `@`, a tab or a
carriage return gets a leading `'`, so a spreadsheet shows the text instead of running it (JRN-14).
_Avoid_: Escaping, sanitising (those mean other things in this project)

**Setup**:
An entry in the Member's playbook: name, description, timeframes, Rules and typical Confluences; active or retired. A
Trade has at most one.
_Avoid_: Strategy, system, pattern

**Rule** (of a Setup):
One item of a Setup's ordered checklist; becomes an item of the Pre-trade checklist.
_Avoid_: Condition, criterion (a Discipline rule is something else)

**Plan**:
The reason for a Trade, written before or after it: Setup, thesis, Confluences, higher-timeframe context, rationale,
Invalidation, confidence, emotions before, and the Pre-trade checklist's answers. "Require plan" makes a complete Plan
(thesis, Invalidation, confidence) a condition for opening a Planned trade.
_Avoid_: Trade idea, notes, journal entry

**Confluence**:
A reason that supports the entry, picked from the Setup's list or written freely.
_Avoid_: Signal, factor

**Invalidation**:
What would prove the thesis wrong.
_Avoid_: Stop reason, exit condition

**Pre-trade checklist**:
The questions answered while planning a Trade: the Setup's Rules plus "Avoid: <Mistake>" for the Member's three most
frequent Mistakes of their last 30 Closed trades.
_Avoid_: Checklist template, preflight

**Screenshot**:
An image of a Trade's chart at a Stage (before entry, at entry, at exit, review), uploaded, pasted, or a TradingView
link stored as a link; private, counted against the Member's quota.
_Avoid_: Attachment, chart (the market's), picture

**Storage usage**:
The bytes a Member's Screenshot files take in the journal, shown against the quota (`quota.journalImageMb`, 500 MB by
default); a TradingView link takes none.
_Avoid_: Disk space, storage limit

**Chart reading**:
Values read from a Screenshot by the chart reader that pre-fill empty form fields, each marked until the Member
confirms it; never saved by itself.
_Avoid_: OCR result, auto-fill, detection

**Review**:
What the Member writes after a Trade closes: whether the Plan was followed, the Mistakes and their cost, emotions after,
what went well, the lesson, and a lesson Post. A Closed trade without one is "to review".
_Avoid_: Post-mortem, debrief, evaluation (not a Weekly review)

**Mistake**:
An error in the Member's list, in one of four groups (plan, execution, risk, psychology), marked on a Trade with an
estimated cost in R; it can be retired or merged into another. The default Mistakes are copied into the Member's own
list on the first visit and are edited, retired and merged like the Member's own. A retired Mistake stays on its Trades
but cannot be added to another; a merged one is retired for good.
_Avoid_: Error, fault, tag

**Import**:
Reading the closed positions of an MT5 report or a CSV into a Trading account. A Dry run shows the rows without saving;
the saved result is an Import batch, which can be undone (deleting the Trades it created). A position already imported
(same Position id) is updated in its execution only.
_Avoid_: Sync, upload

**Position id**:
MT5's number of a position, which identifies an imported Trade within its Trading account.
_Avoid_: Ticket, order number

**Analytics**:
The figures of the Closed trades of a filter: win rate, averages and Expectancy in R, Profit factor, Drawdown, streaks,
breakdowns and the Equity curve.
_Avoid_: Stats, report, dashboard (a Staff term)

**Expectancy**:
The average result per Closed trade, in R and in money.
_Avoid_: Edge (the site's name), average return

**Profit factor**:
The sum of winning Net results divided by the size of the sum of losing ones.
_Avoid_: Gain ratio

**Drawdown**:
The largest fall from a running peak of the cumulative result, in R and in money.
_Avoid_: Loss streak (a run of losing Trades)

**Equity curve**:
The cumulative R after each Closed trade, in closing order.
_Avoid_: Balance chart, P&L chart

**Weekly review**:
The Member's review of one ISO week (Monday to Sunday in their time zone), created on Monday with the week's figures,
top Mistakes and best and worst Trades, plus their notes and the focus for the next week. The figures are a snapshot:
"Recompute" takes them again while the review is open; a completed review keeps them.
_Avoid_: Weekly report, recap, Review (a single Trade's)

**ISO week**:
A week as ISO 8601 numbers it, written `yyyy-Www` (`2026-W50`): Monday to Sunday, week 1 being the one that holds the
year's first Thursday, so a year has 52 or 53 weeks and the days around New Year may belong to the other year's week
(2026-W53 runs from 28 December 2026 to 3 January 2027).
_Avoid_: Calendar week, week number (without the year)

**Discipline rule**:
A limit the Member sets on themselves: a pause of N minutes after a losing Trade, at most N Trades a day.
_Avoid_: Rule (alone; a Setup's Rule is something else), limit (a forum term)

**Rule alert**:
The flag on a Trade entered against a Discipline rule, and the in-app Notification it causes when the entry is recent.
_Avoid_: Warning, violation, breach (in the UI)

**Journal settings**:
The Member's own settings of the Journal: "Require plan" and the limits of the two Discipline rules (0 turns one off);
the defaults (no plan required, 30 minutes, 3 Trades a day) hold until the Member saves their own.
_Avoid_: Preferences (a Notification term), rule settings, configuration

**Shared trade**:
An anonymised copy of one Closed trade the owner posted as a Thread in "Trade reviews": the Instrument, direction,
timeframe, Setup, days, R-multiple and the texts and Screenshots they ticked, never money, sizes, prices or account
details. It never changes with the Trade; unsharing hides the Thread.
_Avoid_: Published trade, public trade, trade post

## Notification

**Account email**:
An email about the Member's own Account (verification, password reset, "already registered", email change, Invitation,
Data export ready, deletion scheduled); always sent, even past the Daily cap, and never turned off by preferences.
_Avoid_: Transactional email, system email

**Email template**:
The subject, HTML body and text body of one kind of email, with its named variables; seeded with the platform and
editable by an Administrator.
_Avoid_: Mail layout, message template

**Email delivery**:
One email to one address and its outcome: pending, sent, failed after retries, or discarded.
_Avoid_: Message, send, mail job

**Priority**:
The order in which Email deliveries are sent: Account emails, then notifications, digests and the newsletter.
_Avoid_: Queue, importance

**Daily cap**:
The most emails the platform sends in one UTC day, just under the email provider's free limit; Account emails always go,
the other Priorities wait for the next day.
_Avoid_: Quota, rate limit

**Notification**:
A short message in a Member's bell about something that concerns them (a Reply in a watched Thread, a Mention, an
Accepted answer, a Report decision, the Moderation queue); it is read or unread and belongs to that Member only.
_Avoid_: Alert (a Phase 3 rule alert is one type), event (a technical term), message

**Notification type**:
What a Notification is about; each type has its own Channel in the Member's Preferences.
_Avoid_: Category, kind (a blog term)

**Channel**:
How a Member hears about one Notification type: In-app, Email, Digest or Off.
_Avoid_: Medium, delivery method

**Preferences**:
A Member's Channel for every Notification type, and their Digest frequency.
_Avoid_: Notification settings, subscriptions (a Watch level is a forum term)

**Digest**:
A daily or weekly email that gathers a Member's Digest-channel Notifications and the new Posts; sent only when there is
something new.
_Avoid_: Summary, newsletter (a Newsletter issue is written by an Administrator)

**Unsubscribe link**:
A link in every non-Account email that turns that kind of email off at once, without logging in.
_Avoid_: Opt-out link

**Unsubscribe token**:
The secret inside an Unsubscribe link: a new one for every email sent, naming what it can turn off (one Notification
type of one Member, their Digest, or one Subscriber); it never expires and can only switch emails off.
_Avoid_: Opt-out code, unsubscribe key

**Newsletter**:
The email list of people who asked to receive the site's Newsletter issues; Members and Guests can both subscribe.
_Avoid_: Mailing list, Kit list, digest

**Subscriber**:
An email address on the Newsletter: pending until confirmed, confirmed, or unsubscribed; a Member may be one.
_Avoid_: Member (a Member has an Account), follower, contact

**Double opt-in**:
Joining the Newsletter takes two steps: the form, then the confirmation link sent to the address (valid 7 days).
_Avoid_: Confirmation, verification (that is an Identity term)

**Newsletter issue**:
One email an Administrator writes (or builds from a Post) and sends to every confirmed Subscriber within the Daily cap.
_Avoid_: Campaign, broadcast, blast

**Test send**:
A Newsletter issue sent only to the Administrator writing it, to check it before the real send.
_Avoid_: Preview (a Preview link is a blog term), draft send

**Kit import**:
An Administrator's one-time upload of the Old site's subscriber list exported from Kit: confirmed Kit subscribers become
confirmed Subscribers, unsubscribed ones are kept as unsubscribed so they are never mailed; nobody is emailed by it.
_Avoid_: Migration, sync, list import

## Admin

**Audit log**:
The record of every sensitive action on the platform, readable by Administrators and kept two years.
_Avoid_: Activity log, history

**Audit entry**:
One sensitive action in the Audit log: the Actor, the action, the Target, the IP address, the values before and after,
and the time.
_Avoid_: Audit event (the message that carries it), log line

**Actor**:
The Account that performed an audited action, or "system" for a scheduled job.
_Avoid_: User, author

**Target**:
What an audited action changed, named by its kind and id (an Account, a Session, a post).
_Avoid_: Subject, object

**Site settings**:
The values an Administrator changes without a release: the site's name, tagline, description, social links,
Announcement banner, whether registration is open, Trust-level thresholds, forum limits and upload quotas. Each change
is audited.
_Avoid_: Config, configuration, environment

**Announcement banner**:
A short message shown at the top of every page until an Administrator clears it.
_Avoid_: Notice, alert bar

**Beta badge**:
The mark beside the site name while the site runs as the beta (`SITE_BETA`) and the Site setting `site.betaBadge` is on.
_Avoid_: Beta label, preview tag

**Dashboard**:
The Staff's overview page: Members, Posts, forum activity, open Reports, email sent against the Daily cap, Dead letters,
and the last backup and restore test.
_Avoid_: Home, stats page, analytics

**Review queue**:
The Posts in review, each with what changed since its last published Revision, where an Administrator approves,
schedules or sends back.
_Avoid_: Moderation queue (a forum term), approvals

**Republication**:
A Post in review that was published before (it has a first publication time); the Review queue compares it with its
last published Revision instead of showing it all as new.
_Avoid_: re-release, update post

## Platform (operations terms Staff meet)

**Event**:
A fact one module announces after its change commits (an Account was registered, an Account was deleted), so that other
modules react to it later.
_Avoid_: Message, notification (a Notification is something a Member reads)

**Outbox**:
Where a module keeps its Events until every module that reacts to them has done so.
_Avoid_: Queue

**Inbox**:
A module's record of the Events it has already handled, so a repeated Event changes nothing.
_Avoid_: Processed list

**Dead letter**:
An Event that one module could not handle after its retries; it waits for an Administrator to send it again.
_Avoid_: Failed event, poison message

**Re-drive**:
An Administrator's sending of a Dead letter again to the one subscriber that failed; recorded in the Audit log of the
module that holds the Dead letter. The other choice is to discard it.
_Avoid_: Replay, retry (a retry is the automatic attempt before a Dead letter exists)

**Sensitive event**:
An Event that carries a Single-use link or an email address; it is deleted once handled and its Dead letter keeps no
copy, so it cannot be sent again.
_Avoid_: Secret event, private event

**URL comparison**:
The check, URL by URL, that the platform answers every address of the Old site's sitemap and feed with the same page:
status, title, description, Open Graph tags and canonical (`scripts/compare-urls.sh`); green on every URL before the
Cut-over.
_Avoid_: Crawl, SEO audit, diff

**Cut-over**:
The owner's switch of the domain `edgefromzero.com` from the Old site to the platform (DEPLOYMENT.md §10), with a rollback
in five minutes for 30 days.
_Avoid_: Go-live, migration, launch (the launch is the whole of Phase 4)

**Launch stack**:
The production compose file started on one machine with test values and Mailpit as the mail server
(`deploy/e2e/stack.sh`); the Playwright launch tests, the Launch check and the Restore drill run against it.
_Avoid_: Test environment, staging (there is no staging server)

**Launch check**:
The read-only check of a running site before and after the Cut-over: security headers, hidden management endpoints, the
login attempt limit and a written privacy policy (`deploy/prod/test/check-launch.sh`).
_Avoid_: Security scan, smoke test (the smoke test is the stubbed Playwright run of OPS-09)

**Redirect host**:
A host name that only sends visitors to the site: after the Cut-over `www.edgefromzero.com` and `beta.edgefromzero.com`
answer every request with `301` to the same path and query on `edgefromzero.com` (`REDIRECT_HOSTS`, a second Caddy site
block).
_Avoid_: Alias, mirror (nothing is served there)

**Cut-over check**:
The owner's check right after the Cut-over (`scripts/check-cutover.sh`): the URL comparison against the apex, the feed,
the share preview tags of three posts, the Redirect hosts, robots and indexing, then the Launch check.
_Avoid_: Smoke test, go-live check

**Maintenance page**:
The static page Caddy answers with `503` and `Retry-After: 60` for a page request while the app is down or being deployed.
_Avoid_: Downtime page, error page (the error page is the SPA's "Something went wrong")

**Restore drill**:
A timed rehearsal of restoring the site from its backup into empty volumes, checked by comparing row counts
(`deploy/backup/test/restore-drill.sh`); its times are kept in DEPLOYMENT.md §9.
_Avoid_: Restore test (the monthly automatic check of OPS-11 into a throwaway database)
