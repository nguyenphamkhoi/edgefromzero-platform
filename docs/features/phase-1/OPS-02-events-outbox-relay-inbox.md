# OPS-02 — Events: outbox, in-process relay, inbox, dead letters

| | |
|---|---|
| Phase | 1 — Foundation, identity, admin core, deploy |
| Module | common (+ an infrastructure migration in each of the six schemas) |
| Status | Done |
| Depends on | OPS-01 |
| Source | [FEATURES.md](../../FEATURES.md) → Phase 1, OPS-02 |

## 1. Goal

A module publishes an event in its business transaction and every subscriber in any module receives it about a second
later, exactly once in effect, with retries and dead letters, as ADR 0004 describes.

## 2. API

None over HTTP. Java API in `com.edgefromzero.common.event`:

| Type | Use |
|---|---|
| `OutboxPublisher.publish(String schema, String type, int version, Object payload)` and `publishSensitive(…)` | Writes one `<schema>.outbox_events` row; requires an active transaction (`MANDATORY`) |
| `EventEnvelope` record | `eventId` (UUID v7), `type`, `version`, `occurredAt`, `producer`, `payload` (JSON) |
| `@EventSubscriber(name, patterns, schema)` | On a public method `void on(EventEnvelope e)` in a module's `infrastructure`; `schema` = the subscriber's module (its inbox) |
| `AuditRecorder.record(String module, AuditEntry entry)` | Publishes `<module>.audit.recorded` (version 1) through the outbox |
| `InProcessEvents.deliverTo(String subscriberName, EventEnvelope)` | Test helper in `src/test/java/com/edgefromzero/common/event/` (one Maven module: every module's tests see it): delivers in the test's thread with the inbox check |

## 3. Rules and acceptance criteria

- [ ] ADR 0004 as written; a subscriber's failure leaves the producer's commit intact; a duplicate delivery changes nothing;
      3 failed rounds give a dead letter; `REDRIVE` re-delivers; a sensitive event's row is deleted after delivery;
      `InProcessEvents.deliverTo` test helper; `*.audit.recorded` contract defined
- [ ] Patterns: `*` matches one dot-separated word, `#` zero or more (`*.audit.recorded`, `identity.user.#`) (derived)
- [ ] The relay of each schema runs every second (`platform.events.relay-interval`, `0` in tests disables it), takes at most
      100 due rows `FOR UPDATE SKIP LOCKED` in a short transaction, delivers outside it, then records the outcome in another
      (derived)
- [ ] Each subscriber call runs in its own transaction: the inbox insert `(event_id, subscriber)` and the subscriber's
      writes commit together; a conflict on the inbox key means "already processed" and is skipped (derived)
- [ ] A subscriber may declare `transactional = false` (for an SMTP send): the inbox row is then written in a short
      transaction after a successful call (derived; used by NTF-02)
- [ ] Outcome: every matching subscriber succeeded or already processed → `PUBLISHED` (sensitive: row deleted);
      `IllegalArgumentException` → dead letter at once for that subscriber; another failure → `attempts + 1`,
      `next_attempt_at` = 1 s doubling up to 5 min; at the third failed round a dead letter for each still-failing
      subscriber and the row becomes `PUBLISHED`; no matching subscriber → `PUBLISHED` (derived)
- [ ] A dead letter set to `REDRIVE` is delivered to its subscriber on the next relay round and becomes `REDRIVEN`
      (sensitive dead letters have `envelope = null` and cannot be re-driven: they stay `DEAD`) (derived)
- [ ] Audit contract, payload of `<module>.audit.recorded` v1: `actorId` (UUID or null for `system`), `actorLabel`
      (handle or `system`), `action` (`<aggregate>.<verb>`, e.g. `user.banned`), `targetType`, `targetId`, `ip` (or null),
      `before`, `after` (JSON objects without secrets), `occurredAt`; documented in ARCHITECTURE §6.4 (derived)
- [ ] Job `<module>.event-cleanup` daily: `PUBLISHED` outbox rows older than 7 days, inbox rows older than 30 days; added
      to ARCHITECTURE §11 (derived, plan §4 gap 9)
- [ ] Jobs use ShedLock (`@SchedulerLock(name = "<module>.<job>")`), the lock table of the schema named by the lock
      name's first segment (derived)
- [ ] Tests: unit tests for pattern matching and backoff; integration tests against PostgreSQL for the relay (commit kept
      on failure, duplicate, three rounds → dead letter, `REDRIVE`, sensitive deletion, `SKIP LOCKED` with two relays)

## 4. Data and events

Migrations `V202612070020__<module>_event_tables.sql` in all six schemas (plan decision 8), DATABASE §3:

- `outbox_events` (`id UUID` pk, `event_type VARCHAR(120)`, `event_version INT`, `payload JSONB`, `sensitive BOOLEAN`,
  `status VARCHAR(16)` check `PENDING`/`PUBLISHED`, `attempts INT`, `next_attempt_at`, `created_at`, `published_at`);
  index `outbox_events_status_next_idx` (`status`, `next_attempt_at`).
- `inbox_events` (pk `event_id`, `subscriber VARCHAR(120)`; `processed_at`).
- `event_dead_letters` (`id`, `event_id`, `subscriber`, `event_type`, `envelope JSONB` null when sensitive, `error TEXT`
  (first 4 000 characters, no personal data), `status` check `DEAD`/`REDRIVE`/`REDRIVEN`, `created_at`, `updated_at`,
  `redriven_at`); `event_dead_letters_event_subscriber_uq`.
- `shedlock` (`name VARCHAR(64)` pk, `lock_until`, `locked_at`, `locked_by`).

DATABASE.md §3 marked "built" with the column names above (gap 8).

## 5. Security

Sensitive events (a single-use link or an email address, ADR 0025) never leave a copy: row deleted after delivery, dead
letter without envelope, payload never logged. Error texts stored in dead letters are the exception class and message of
our own code only.

## 6. Frontend

—

## 7. Result

Slice A1: the event tables of all six schemas (outbox, inbox, dead letters, `shedlock`; one migration per schema, so the
inbox and dead-letter tables exist already), `OutboxPublisher` (`publish`, `publishSensitive`, `MANDATORY`), `EventEnvelope`,
`@EventSubscriber` (with `transactional`), `TopicPattern`, `EventSubscriberRegistry` (a `BeanPostProcessor`), `EventRelay.runRound(schema)`
with the `EventRelayJobs` (`<module>.outbox-relay`, `platform.events.relay-interval` in milliseconds, 0 disables), ShedLock
(`SchemaLockProvider`: the first segment of the lock name picks `<schema>.shedlock`; `SchedulingConfig`). A round marks a
row `PUBLISHED` when every matching subscriber returned; a failing row stays `PENDING` without backoff. Slice A2 adds: the
inbox check and subscriber transaction in `SubscriberDelivery`, backoff and `attempts`, dead letters and `REDRIVE`, deletion
of sensitive rows, `InProcessEvents.deliverTo`, `AuditRecorder` and the ARCHITECTURE 6.4 contract, the `event-cleanup` job
(+ ARCHITECTURE 11), and the relay integration tests. Unit tests: `TopicPatternTest`, `EventSubscriberRegistryTest`;
integration tests (skipped without Docker): `OutboxPublisherIT`.

Slice A2: `SubscriberDelivery` runs a transactional subscriber in its own transaction with the inbox insert (`ON CONFLICT DO
NOTHING`; zero rows = already processed) and, for `transactional = false`, writes the inbox row after a successful call.
`EventRelay.runRound` now applies `RelayPolicy` (backoff 1 s doubling to 5 min, `attempts`, dead letter at the third failed
round, at once for `IllegalArgumentException`, `PUBLISHED` without a subscriber), skips subscribers that already have a dead
letter, handles `REDRIVE` (`REDRIVEN`; a dead letter without envelope goes back to `DEAD`) and deletes a sensitive row after
delivery (its dead letter has no envelope). `AuditEntry` + `AuditRecorder` (contract in ARCHITECTURE 6.4), `EventCleanup` +
`EventCleanupJobs` (`<module>.event-cleanup`, daily 03:30 UTC, `platform.events.cleanup-cron`, `-` disables; ARCHITECTURE 11),
test helper `InProcessEvents.deliverTo`. Unit tests: `RelayPolicyTest`, `AuditEntryTest`. Integration tests (skipped without
Docker): `EventRelayIT` (13 cases: commit kept on failure, not-due row, duplicate by `deliverTo` and by a prefilled inbox,
three rounds, contract error, `REDRIVE` ok and failing again, sensitive deletion, sensitive dead letter not re-drivable,
non-transactional inbox, two relays at once), `EventCleanupIT` (retention, `AuditRecorder`).

Deviations (decisions): (1) the claim pushes `next_attempt_at` one minute ahead (a lease), so a second relay does not take the
rows being delivered; a crash retries them after the minute. (2) Dead letters live in the producer's schema (the relay's),
the inbox in the subscriber's. (3) A dead letter stores the exception class, and the message only for `com.edgefromzero.`
classes, cut at 4 000 characters. (4) Env var `PLATFORM_EVENTS_CLEANUP_CRON` (default `0 30 3 * * *`) added with its default
in `application.yml`; neither it nor `PLATFORM_EVENTS_RELAY_INTERVAL` is in LOCAL_DEVELOPMENT.md or `.env.example` (optional,
defaults suffice). No new migration (all tables came with A1's `V202612070020`).

Summary of OPS-02 (A1 + A2): files in `common/event/` (publisher, envelope, annotation, pattern, registry, delivery, relay,
policy, jobs, cleanup, audit) and `common/lock/`; migrations `V202612070020__<module>_event_tables.sql` x6; ShedLock 7.10.1 in
`pom.xml`; events: only the contract `<module>.audit.recorded` v1. Commands: `./mvnw clean verify -Dmodule=common` (58 unit and
architecture tests green, 24 ITs skipped without Docker), `spotless:apply` + `spotless:check` green. Not run: every
integration test (`OutboxPublisherIT`, `EventRelayIT`, `EventCleanupIT`) for lack of Docker; JaCoCo coverage not measured.
- Verified 2026-12-10 on the work machine (Docker): `(cd backend && ./mvnw clean verify -Dit.requireDocker=true)` green, 504 unit tests and 131 integration tests (commit cf55aab made the ITs independent of the database clock). Status `Done`.
