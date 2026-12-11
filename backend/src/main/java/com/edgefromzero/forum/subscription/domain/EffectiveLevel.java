package com.edgefromzero.forum.subscription.domain;

import java.util.Objects;
import java.util.Optional;

/**
 * The Watch level that applies to a Member, and whether it is inherited (from the Category, or the default
 * {@code NORMAL}) instead of set on the target itself (FRM-10 §3).
 */
public record EffectiveLevel(WatchLevel level, boolean inherited) {

    public EffectiveLevel {
        Objects.requireNonNull(level, "level");
    }

    /**
     * A Thread's level: the Member's Thread row, else their Category row, else {@code NORMAL}. A Thread row
     * {@code NORMAL} overrides a Category {@code WATCHING}.
     */
    public static EffectiveLevel ofThread(Optional<WatchLevel> threadRow, Optional<WatchLevel> categoryRow) {
        if (threadRow.isPresent()) {
            return new EffectiveLevel(threadRow.get(), false);
        }
        return new EffectiveLevel(categoryRow.orElse(WatchLevel.NORMAL), true);
    }

    /** A Category's level: the Member's Category row, else the default {@code NORMAL} (inherited). */
    public static EffectiveLevel ofCategory(Optional<WatchLevel> categoryRow) {
        return categoryRow
                .map(level -> new EffectiveLevel(level, false))
                .orElseGet(() -> new EffectiveLevel(WatchLevel.NORMAL, true));
    }
}
