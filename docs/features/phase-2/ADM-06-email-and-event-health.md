# ADM-06 — Email and event health

| | |
|---|---|
| Phase | 2 — Community |
| Module | admin (+ common `event`, notification, frontend) |
| Status | Planned |
| Depends on | P0 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 2, ADM-06 |

Slices: A0 common (`DeadLetters`) · A admin · B notification · C frontend

## 1. Goal

An Administrator sees failed email deliveries and Dead letters of all six modules with their errors, and retries,
re-drives or discards them.

## 2. API

All need `EMAIL_HEALTH` and `mfa: true`; `page` from 0, `size` ≤ 100 (default 25). `{module}` is one of `identity`,
`content`, `forum`, `journal`, `notification`, `admin`; anything else is `404`.

| Method | Path | Request | Success | Errors (`code`) |
|---|---|---|---|---|
| GET | `/api/v1/admin/dead-letters` | `module?`, `status?` (`DEAD` default, `REDRIVE`, `REDRIVEN`) | `200 {items: [{id, module, eventId, subscriber, eventType, status, error (first 500 characters), sensitive, createdAt, redrivenAt}], page, size, total}`, newest first | `400 VALIDATION_FAILED`, `403` |
| GET | `/api/v1/admin/dead-letters/{module}/{id}` | — | `200` item with full `error` and `envelope` (null when `sensitive`) | `403`, `404` |
| POST | `/api/v1/admin/dead-letters/{module}/{id}/redrive` | — | `200` item, `status = REDRIVE` | `403`, `404`, `409 DEAD_LETTER_STATE_INVALID`, `409 DEAD_LETTER_NOT_REDRIVABLE` |
| DELETE | `/api/v1/admin/dead-letters/{module}/{id}` | — | `204` (the row is deleted) | `403`, `404`, `409 DEAD_LETTER_STATE_INVALID` |
| GET | `/api/v1/admin/email-deliveries` | `status?` (`FAILED` default, `PENDING`, `DISCARDED`), `template?` | `200 {items: [{id, toAddress (masked), userId, templateCode, priority, status, attempts, lastError, nextAttemptAt, createdAt}], page, size, total}`, newest first | `400 VALIDATION_FAILED`, `403` |
| POST | `/api/v1/admin/email-deliveries/{id}/retry` | — | `200` item, `status = PENDING` | `403`, `404`, `409 DELIVERY_STATE_INVALID` |
| POST | `/api/v1/admin/email-deliveries/{id}/discard` | — | `200` item, `status = DISCARDED` | `403`, `404`, `409 DELIVERY_STATE_INVALID` |

Controller methods `listDeadLetters`, `viewDeadLetter`, `redriveDeadLetter`, `discardDeadLetter`, `listFailedDeliveries`,
`retryDelivery`, `discardDelivery`. The email routes are served by the notification module, the dead-letter routes by admin.

## 3. Rules and acceptance criteria

- [ ] Lists of failed email deliveries (retry, discard) and dead letters (re-drive, discard), with the error; Administrators
- [ ] `common.event.DeadLetters` (infrastructure, no business logic, decision 31) lists, finds, re-drives and discards over the six schemas; the schema comes from the `EventSchemas` list, never from request text; discard deletes the row (derived)
- [ ] Re-drive is one conditional `UPDATE … SET status = 'REDRIVE' WHERE status = 'DEAD'`; two concurrent re-drives: one `200`, one `409 DEAD_LETTER_STATE_INVALID`; the relay then delivers it again and sets `REDRIVEN` with `redriven_at` (integration test with a planted dead letter and a test subscriber) (derived, ARCHITECTURE §6.2)
- [ ] A sensitive event's dead letter (no `envelope`) cannot be re-driven (`409 DEAD_LETTER_NOT_REDRIVABLE`) but can be discarded; a row in `REDRIVE` cannot be discarded (derived, glossary "Sensitive event")
- [ ] Audit without a transaction over two modules (B3, plan decision 49): the admin application method (`@Transactional`) calls `DeadLetters.redrive(module, id, actor)` or `discard(module, id, actor)`, whose writes all fall in that module's schema: the conditional update (or delete) of `<module>.event_dead_letters` and `AuditRecorder.record(<module>, …)`, which writes `<module>.outbox_events`; the entry reaches the audit log as `<module>.audit.recorded` (`dead-letter.redriven` / `dead-letter.discarded`, actor the Administrator, target `dead-letter`/id, `after {module, eventType, subscriber}`). The transaction writes no admin table, and for `{module} = admin` it is the admin schema alone; a test re-drives a planted `forum` dead letter and finds the audit row in `forum.outbox_events`, none in `admin.outbox_events` (derived)
- [ ] Delivery retry: `FAILED` → `PENDING` with `attempts = 0` and `next_attempt_at = now` (the sender job and the daily cap apply as usual); discard: `FAILED` → `DISCARDED`; both conditional on the status, anything else is `409 DELIVERY_STATE_INVALID`; audit `email-delivery.retried` and `email-delivery.discarded` (module `notification`) (derived)
- [ ] The address is masked (`a***@example.com`), the error text is cut to 500 characters in lists, nothing personal is logged; variables of a delivery are never returned (derived)
- [ ] `DeadLetters.countByModule(status)` returns the number of rows per module for ADM-03 and equals the listing's totals (hand-over to ADM-03) (derived)
- [ ] Tests: rows planted in each of the six schemas appear with the right module; filters, paging bound, each action's success, `404` (unknown id, unknown module), conflicts above, forbidden (Moderator, Author; Administrator without `mfa`) (derived)

## 4. Data and events

No migration (reserved prefix `V2026121105`): `<module>.event_dead_letters` and `notification.email_deliveries` exist
(DATABASE §3, §8). Reads and conditional updates only; `DeadLetters` touches the dead-letter tables of the six schemas
(infrastructure, not business data, decision 31), each action inside one schema with that schema's outbox; `EmailDeliveries`
gains `failed`, `retry`, `discard` (all in the notification module, audited as `notification`). No business event
published; audit through `AuditRecorder` in the Dead letter's own module (plan decision 49).

## 5. Security

`EMAIL_HEALTH` (Administrator) with `mfa: true` on every method; a path module is parsed to the enum, so no injection into
SQL; envelopes of non-sensitive events can hold ids and facts but never secrets (ADR 0025) and are shown to Administrators only.
Email addresses masked; error texts are shown but never logged.

## 6. Frontend

`admin` chunk, menu "Email and events" behind `<Can perm="EMAIL_HEALTH">`: one page `/admin/email-health`
(`EmailHealthPage`) with tabs "Failed emails" (status filter, template filter, retry and discard with confirmation) and
"Dead letters" (module and status filter, error column expandable, detail drawer with the envelope, re-drive and discard with
confirmation, "cannot be re-driven" note for sensitive rows); count badges on the tabs; each action invalidates its list.
`features/admin/emailhealth/{api.ts,types.ts}`; messages for `DEAD_LETTER_STATE_INVALID`, `DEAD_LETTER_NOT_REDRIVABLE`,
`DELIVERY_STATE_INVALID`.

## 7. Result
