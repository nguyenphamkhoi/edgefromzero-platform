package com.edgefromzero.forum.tag.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** The Tags a Member attaches to a Thread: at most 3 ids, none repeated, none missing. */
public final class TagSelection {

    public static final int MAX_PER_THREAD = 3;

    private TagSelection() {}

    /** The ids in their order; an empty list for none. */
    public static Set<UUID> of(List<UUID> tagIds) {
        if (tagIds == null) {
            return Set.of();
        }
        if (tagIds.size() > MAX_PER_THREAD) {
            throw new TagRejectedException("tagIds may hold at most 3 tags.");
        }
        if (tagIds.stream().anyMatch(Objects::isNull)) {
            throw new TagRejectedException("tagIds must not hold an empty id.");
        }
        var ids = new LinkedHashSet<>(tagIds);
        if (ids.size() != tagIds.size()) {
            throw new TagRejectedException("tagIds must not repeat a tag.");
        }
        return ids;
    }
}
