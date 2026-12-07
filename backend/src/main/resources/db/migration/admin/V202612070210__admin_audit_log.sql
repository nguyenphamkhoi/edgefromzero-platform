-- ADM-02: the audit log, fed by <module>.audit.recorded events; kept 2 years.

CREATE TABLE admin.audit_log (
    id          UUID         NOT NULL,
    event_id    UUID         NOT NULL,
    occurred_at TIMESTAMPTZ  NOT NULL,
    actor_id    UUID,
    actor_label VARCHAR(64)  NOT NULL,
    action      VARCHAR(80)  NOT NULL,
    target_type VARCHAR(40)  NOT NULL,
    target_id   VARCHAR(64)  NOT NULL,
    ip          VARCHAR(45),
    before      JSONB,
    after       JSONB,
    module      VARCHAR(20)  NOT NULL,
    CONSTRAINT audit_log_pk PRIMARY KEY (id),
    CONSTRAINT audit_log_event_uq UNIQUE (event_id)
);

CREATE INDEX audit_log_occurred_idx ON admin.audit_log (occurred_at DESC);
CREATE INDEX audit_log_actor_idx ON admin.audit_log (actor_id);
CREATE INDEX audit_log_target_idx ON admin.audit_log (target_type, target_id);
CREATE INDEX audit_log_action_idx ON admin.audit_log (action);
