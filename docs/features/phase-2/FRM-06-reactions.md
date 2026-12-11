# FRM-06 — Reactions

| | |
|---|---|
| Phase | 2 — Community |
| Module | forum (+ frontend) |
| Status | Planned |
| Depends on | FRM-04 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, FRM-06 |

Slices: A forum · C frontend

## 1. Goal

A Member puts one of five Reactions on someone else's Thread or Reply and takes it back; everyone sees the counts, and the
forum can list Threads by Reactions in a period.

## 2. API

| Method | Path | Access | Request | Success | Errors (`code`) |
|---|---|---|---|---|---|
| POST | `/api/v1/forum/threads/{number}/reactions` | `FORUM_PARTICIPATE` | `{kind}` | `200 {counts, mine}` (toggles: adds or removes) | `400 VALIDATION_FAILED` (unknown kind), `403 MEMBER_MUTED`, `404 THREAD_NOT_FOUND`, `409 OWN_POST_REACTION` |
| POST | `/api/v1/forum/threads/{number}/replies/{replyNumber}/reactions` | `FORUM_PARTICIPATE` | `{kind}` | `200 {counts, mine}` | `400`, `403 MEMBER_MUTED`, `404 REPLY_NOT_FOUND`, `409 OWN_POST_REACTION` |
| GET | `/api/v1/public/forum/threads?sort=top&period=` | public | the FRM-03 query plus `period` (`week` default, `month`, `year`, `all`) | the FRM-03 page ordered by reactions in the period | `400 VALIDATION_FAILED` |

`kind` is one of `thumbs_up`, `heart`, `target`, `bulb`, `laugh` (the signs 👍 ❤️ 🎯 💡 😂). `counts` =
`{thumbs_up: n, …}` for the post, `mine` = the caller's kinds. Thread and reply reads (FRM-03, FRM-04) gain `reactions:
{counts, mine}` (`mine` empty for guests). Method names: `toggleThreadReaction`, `toggleReplyReaction`.

## 3. Rules and acceptance criteria

- [ ] Fixed set (👍 ❤️ 🎯 💡 😂), one of each per member per post, toggle; counts shown; reactions on own posts refused
- [ ] A post is a thread's first post or a reply; the toggle adds the row when absent and deletes it when present; a member may hold several kinds on one post, each once (derived)
- [ ] Own post (thread or reply with `author_id` = caller): `409 OWN_POST_REACTION`; a system thread (no author) takes reactions; a hidden, deleted or unknown target answers `404`; a locked thread still takes reactions (derived)
- [ ] A reaction is a forum write: a muted member gets `403 MEMBER_MUTED` and a member without `FORUM_PARTICIPATE` is refused (derived)
- [ ] Two simultaneous toggles of the same kind by one member end in one row or none and never in a `500`: the primary key (`target_type`, `target_id`, `user_id`, `kind`) violation is handled; multi-thread test (derived)
- [ ] Counts of a thread page and of a reply page come from one grouped query each, `mine` from one query for the caller; no query per row (derived)
- [ ] (hand-over from FRM-03) `sort=top` lists threads by the number of reactions their posts (first post and replies) received with `created_at` in the period, ties by `last_reply_at`; the period is measured by the reaction's time, with `Clock`; hidden threads are left out; before this feature `sort=top` was refused (derived)
- [ ] Reactions of a deleted account stay (plan decision 33); `ForumDataExporter` adds the member's reactions (target, kind, created) (derived)
- [ ] Tests: toggle on and off, own post, unknown kind, muted, another member's counts unchanged, `top` ordering with a fixed clock across the period edge (derived)

## 4. Data and events

DATABASE §6 `reactions`: (`target_type` `THREAD`/`REPLY`, `target_id`, `user_id`, `kind`) as primary key, `created_at`;
check `kind IN ('thumbs_up','heart','target','bulb','laugh')` and on `target_type` (DATABASE §6 row to name the target
types); index on (`target_type`, `target_id`) and on `created_at`. No foreign key to the target (one table, two parents; the
application checks it). Migration `V202612112300__forum_reactions.sql`. No event: counts are read by query (plan decision
21), and a reaction notification is not in the notification types.

## 5. Security

`FORUM_PARTICIPATE` plus the mute check; the author of the target cannot react, which the data-level check enforces in the
application method. Public reads show counts only, never who reacted. No audit entry (a reaction is not a sensitive
action).

## 6. Frontend

Public chunk: `ReactionBar` under each post (five buttons with counts, pressed state from `mine`, `aria-pressed`, labelled
for screen readers, disabled with a tooltip on own posts and for guests, who are sent to login), a "Top" tab with a period
select on the category and forum lists. Reactions update optimistically and roll back on an error; TanStack Query keys are
invalidated for the thread. Tests: toggle, own-post disabled, top tab request.

## 7. Result
