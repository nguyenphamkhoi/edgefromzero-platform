package com.edgefromzero.content.redirect.application;

import com.edgefromzero.content.redirect.domain.Redirect;
import com.edgefromzero.content.redirect.domain.RedirectPath;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code content.redirects}. */
public interface RedirectStore {

    Optional<Redirect> findById(UUID id);

    /** The Redirect whose source is {@code from}, if there is one. */
    Optional<Redirect> findBySource(RedirectPath from);

    /** True when a Post of any status holds {@code slug} now. */
    boolean postHolds(String slug);

    /** Inserts a new Redirect; {@code redirects_from_uq} refuses a second one from the same path. */
    void insert(Redirect redirect, String actor);

    /** Writes the Redirect's target; false when the row is gone. */
    boolean updateTarget(Redirect redirect, String actor);

    /**
     * The collapse of a slug change: every Redirect whose target is {@code oldTarget} now points to {@code newTarget}.
     * Returns how many were rewritten.
     */
    int retargetAll(RedirectPath oldTarget, RedirectPath newTarget, String actor, Instant now);

    /** False when the row is gone. */
    boolean delete(UUID id);

    /** Newest first; {@code contains} (null for every row) is searched in both paths, case-insensitive. */
    List<Redirect> search(String contains, int page, int size);

    long count(String contains);

    /**
     * The public API's {@code 301}: when a Redirect from {@code from} leads to a Published Post, counts the hit
     * ({@code hits + 1}, {@code last_hit_at = now}) and answers the target; otherwise counts nothing.
     */
    Optional<RedirectPath> hitPublished(RedirectPath from, Instant now);
}
