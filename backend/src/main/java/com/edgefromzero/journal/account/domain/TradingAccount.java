package com.edgefromzero.journal.account.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One broker account a Member journals (JRN-01). Only its owner reads or changes it; an account with Trades is archived
 * rather than deleted (Phase 3 plan, decision 34). {@code loginLinked} is true once an Import stored the hash of the
 * report's login (JRN-03, decision 14); the number itself is never kept.
 */
public final class TradingAccount {

    private final UUID id;
    private final UUID userId;
    private final boolean loginLinked;
    private final Instant createdAt;
    private final long version;
    private AccountDetails details;
    private boolean archived;
    private Instant updatedAt;

    public TradingAccount(
            UUID id,
            UUID userId,
            AccountDetails details,
            boolean archived,
            boolean loginLinked,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        this.id = id;
        this.userId = userId;
        this.details = details;
        this.archived = archived;
        this.loginLinked = loginLinked;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** A new account, not archived and not linked to a login. */
    public static TradingAccount create(UUID id, UUID userId, AccountDetails details, Instant now) {
        return new TradingAccount(id, userId, details, false, false, now, now, 0);
    }

    /** Takes the new fields and the archived flag; the stored version grows by one on write. */
    public void change(AccountDetails next, boolean archive, Instant now) {
        details = next;
        archived = archive;
        updatedAt = now;
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public AccountDetails details() {
        return details;
    }

    public boolean archived() {
        return archived;
    }

    public boolean loginLinked() {
        return loginLinked;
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
