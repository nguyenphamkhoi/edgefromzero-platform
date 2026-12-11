package com.edgefromzero.content.redirect.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * A Redirect (CMS-06): an old Post path that answers {@code 301} to the path a Post holds now. Chains never exceed one
 * hop: a Redirect is stored pointing to the final target ({@link #finalTarget}), and a slug change rewrites every
 * Redirect that pointed to the old path. A Redirect that would lead back to its own source is refused.
 */
public final class Redirect {

    /** The only status code a Redirect answers with ({@code redirects_status_chk}). */
    public static final int STATUS_CODE = 301;
    /** How many hops {@link #finalTarget} follows before it treats the chain as a loop. */
    static final int MAX_HOPS = 10;

    private final UUID id;
    private final RedirectPath from;
    private RedirectPath to;
    private final long hits;
    private final Instant lastHitAt;
    private final Instant createdAt;
    private Instant updatedAt;

    /** Every column, as stored. */
    public Redirect(
            UUID id,
            RedirectPath from,
            RedirectPath to,
            long hits,
            Instant lastHitAt,
            Instant createdAt,
            Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.from = Objects.requireNonNull(from, "from");
        this.to = Objects.requireNonNull(to, "to");
        this.hits = hits;
        this.lastHitAt = lastHitAt;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /** A new Redirect with no hits; {@code to} must already be the final target. {@code from = to} is a loop. */
    public static Redirect create(UUID id, RedirectPath from, RedirectPath to, Instant now) {
        if (from.equals(to)) {
            throw new RedirectLoopException(from);
        }
        return new Redirect(id, from, to, 0, null, now, now);
    }

    /**
     * The final target of a Redirect from {@code from} to {@code to}: {@code to} itself, or, when {@code to} is the
     * source of another Redirect ({@code targetOf}), that Redirect's target, followed until a path is no source. A
     * chain that reaches {@code from}, or runs longer than {@value #MAX_HOPS} hops, is a loop.
     */
    public static RedirectPath finalTarget(
            RedirectPath from, RedirectPath to, Function<RedirectPath, Optional<RedirectPath>> targetOf) {
        var current = to;
        for (int hop = 0; hop <= MAX_HOPS; hop++) {
            if (current.equals(from)) {
                throw new RedirectLoopException(from);
            }
            var next = targetOf.apply(current);
            if (next.isEmpty()) {
                return current;
            }
            current = next.get();
        }
        throw new RedirectLoopException(from);
    }

    /** Points the Redirect to {@code finalTarget}; false when it already did. {@code finalTarget = from} is a loop. */
    public boolean retarget(RedirectPath finalTarget, Instant now) {
        if (finalTarget.equals(from)) {
            throw new RedirectLoopException(from);
        }
        if (finalTarget.equals(to)) {
            return false;
        }
        to = finalTarget;
        updatedAt = now;
        return true;
    }

    public UUID id() {
        return id;
    }

    public RedirectPath from() {
        return from;
    }

    public RedirectPath to() {
        return to;
    }

    public int statusCode() {
        return STATUS_CODE;
    }

    public long hits() {
        return hits;
    }

    public Instant lastHitAt() {
        return lastHitAt;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
