-- Infrastructure tables of the in-process events (ADR 0004): outbox, inbox, dead letters; ShedLock's lock table.

CREATE TABLE notification.outbox_events (
    id              UUID         NOT NULL,
    event_type      VARCHAR(120) NOT NULL,
    event_version   INT          NOT NULL,
    payload         JSONB        NOT NULL,
    sensitive       BOOLEAN      NOT NULL DEFAULT FALSE,
    status          VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    published_at    TIMESTAMPTZ,
    CONSTRAINT outbox_events_pk PRIMARY KEY (id),
    CONSTRAINT outbox_events_status_chk CHECK (status IN ('PENDING', 'PUBLISHED'))
);

CREATE INDEX outbox_events_status_next_idx ON notification.outbox_events (status, next_attempt_at);

CREATE TABLE notification.inbox_events (
    event_id     UUID         NOT NULL,
    subscriber   VARCHAR(120) NOT NULL,
    processed_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT inbox_events_pk PRIMARY KEY (event_id, subscriber)
);

CREATE TABLE notification.event_dead_letters (
    id          UUID         NOT NULL,
    event_id    UUID         NOT NULL,
    subscriber  VARCHAR(120) NOT NULL,
    event_type  VARCHAR(120) NOT NULL,
    envelope    JSONB,
    error       TEXT         NOT NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'DEAD',
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    redriven_at TIMESTAMPTZ,
    CONSTRAINT event_dead_letters_pk PRIMARY KEY (id),
    CONSTRAINT event_dead_letters_status_chk CHECK (status IN ('DEAD', 'REDRIVE', 'REDRIVEN')),
    CONSTRAINT event_dead_letters_event_subscriber_uq UNIQUE (event_id, subscriber)
);

CREATE TABLE notification.shedlock (
    name       VARCHAR(64)  NOT NULL,
    lock_until TIMESTAMPTZ  NOT NULL,
    locked_at  TIMESTAMPTZ  NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    CONSTRAINT shedlock_pk PRIMARY KEY (name)
);
