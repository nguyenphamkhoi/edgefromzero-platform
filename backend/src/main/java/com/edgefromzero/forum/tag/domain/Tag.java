package com.edgefromzero.forum.tag.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A forum Tag. Moderators create, rename and delete it; the Slug is made from the first name and never changes, so
 * {@code /forum/tag/<slug>} links keep working after a rename.
 */
public final class Tag {

    private final UUID id;
    private final String slug;
    private final Instant createdAt;
    private String name;
    private Instant updatedAt;

    public Tag(UUID id, String slug, String name, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.slug = slug;
        this.name = name;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /** A new Tag; its Slug is the one of {@code name}. */
    public static Tag create(UUID id, TagName name, Instant now) {
        return new Tag(id, name.slug(), name.name(), now, now);
    }

    /** Takes the new name and keeps the Slug; false (and nothing changed) when the name is the same. */
    public boolean rename(TagName next, Instant now) {
        if (next.name().equals(name)) {
            return false;
        }
        name = next.name();
        updatedAt = now;
        return true;
    }

    /** The fields of an audit entry of the creation or deletion. */
    public Map<String, Object> auditFields() {
        return Map.of("slug", slug, "name", name);
    }

    public UUID id() {
        return id;
    }

    public String slug() {
        return slug;
    }

    public String name() {
        return name;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
