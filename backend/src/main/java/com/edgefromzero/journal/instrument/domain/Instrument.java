package com.edgefromzero.journal.instrument.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * An Instrument of one Member (JRN-01): the contract specification used to compute Trade results. Each Member has their
 * own rows, started from the default list ({@code seedKey} set) and edited freely; one a Trade uses cannot be deleted
 * (Phase 3 plan, decision 34).
 */
public final class Instrument {

    private final UUID id;
    private final UUID userId;
    private final String seedKey;
    private final Instant createdAt;
    private final long version;
    private InstrumentSpec spec;
    private Instant updatedAt;

    public Instrument(
            UUID id,
            UUID userId,
            InstrumentSpec spec,
            String seedKey,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        this.id = id;
        this.userId = userId;
        this.spec = spec;
        this.seedKey = seedKey;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** An Instrument the Member adds ({@code seedKey} null). */
    public static Instrument create(UUID id, UUID userId, InstrumentSpec spec, Instant now) {
        return new Instrument(id, userId, spec, null, now, now, 0);
    }

    /** The Member's copy of a default. */
    public static Instrument fromDefault(UUID id, UUID userId, DefaultInstrument entry, Instant now) {
        return new Instrument(id, userId, entry.spec(), entry.seedKey(), now, now, 0);
    }

    /** Takes the new specification; the stored version grows by one on write. */
    public void change(InstrumentSpec next, Instant now) {
        spec = next;
        updatedAt = now;
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public InstrumentSpec spec() {
        return spec;
    }

    /** The default's key for a copied default, null for one the Member added. */
    public String seedKey() {
        return seedKey;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
