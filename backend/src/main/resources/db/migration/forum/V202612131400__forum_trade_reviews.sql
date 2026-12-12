-- JRN-15: the System category "Trade reviews" and the link from a Shared trade to its Thread (ADR 0032). The
-- subscriber forum.shared-trade creates one Thread per Shared trade of the journal in this Category, with the owner as
-- author; shared_trade_threads keeps it to one (insert with ON CONFLICT (share_id) DO NOTHING) and lets
-- journal.trade.unshared find the Thread to hide. share_id is the journal's id; no foreign key leaves the schema.

-- The fixed id lets every environment name the same row; only its name, description, colour and position are editable.
INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name, description,
                              position, colour, who_can_start, qa_mode, system_key)
VALUES ('0193b5a0-0000-7000-8000-000000000002', now(), now(), 'system', 'system', 0, 'trade-reviews',
        'Trade reviews', 'Trades members chose to share from their journal, without money, sizes or prices.', 1,
        '#059669', 'STAFF', FALSE, 'TRADE_REVIEWS');

CREATE TABLE forum.shared_trade_threads (
    share_id   UUID        NOT NULL,
    thread_id  UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT shared_trade_threads_pkey PRIMARY KEY (share_id),
    CONSTRAINT shared_trade_threads_thread_fk FOREIGN KEY (thread_id) REFERENCES forum.threads (id),
    CONSTRAINT shared_trade_threads_thread_uq UNIQUE (thread_id)
);

COMMENT ON TABLE forum.shared_trade_threads IS 'JRN-15: the Thread created for each Shared trade of the journal';
