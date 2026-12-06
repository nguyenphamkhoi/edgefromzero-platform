# 0004. Events are delivered in-process from a transactional outbox

- Status: Accepted
- Date: 2026-12-06
- Feature: OPS-02

## Context

A change in one module often causes a change in another: a published post gets a forum thread, a reply notifies
subscribers, every module records audit entries in the admin module. Boundary rule B3 forbids one transaction over two
modules' tables. Without a broker (ADR 0003), the events must still survive a crash between the commit and the handling,
and a subscriber must be safe against a second delivery.

| Option | Why not chosen |
|---|---|
| Spring `@TransactionalEventListener` alone | An event is lost when the process stops between the commit and the listener; no retry, no dead letter |
| Direct calls into the other module | Couples the transactions; a failure in notification would roll back a forum reply |
| Spring Modulith's event publication registry | A new library |

## Decision

EduMng's in-process design (its ADR 0038), built from the start:

1. `OutboxPublisher` writes an `<module>.outbox_events` row in the business transaction. Envelope: event id (UUID v7),
   type `<module>.<aggregate>.<past-tense-verb>`, version, time, producer, payload.
2. A relay per schema (every second, 100 due rows, `FOR UPDATE SKIP LOCKED`) calls every `@EventSubscriber(name,
   patterns)` method whose pattern matches the type (`*` one word, `#` zero or more), each in its own transaction outside
   the relay's.
3. A subscriber checks `<module>.inbox_events` (unique on event id + subscriber name) first: a second delivery does nothing.
4. All succeeded → `PUBLISHED` (a sensitive event's row, one that carries a single-use link, is deleted). An
   `IllegalArgumentException` → a dead letter at once. Another failure → backoff 1 s doubling to 5 min; after 3 failed
   rounds a dead letter in `<module>.event_dead_letters`, re-driven by setting its status to `REDRIVE`.
5. Tests deliver an envelope to one subscriber in the test's thread (`InProcessEvents.deliverTo`); the relay's retries and
   dead letters are tested once against PostgreSQL.

## Consequences

- At-least-once delivery, never lost; subscribers are idempotent by construction.
- Delivery happens about a second after the commit; the UI must not expect a notification in the same response.
- A slow subscriber holds the relay's thread for its schema; at this size a round is short.
- Dead letters are rows, backed up with the data, and counted on the admin dashboard.
