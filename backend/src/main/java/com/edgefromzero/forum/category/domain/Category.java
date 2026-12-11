package com.edgefromzero.forum.category.domain;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A forum Category. The Slug is fixed at creation ({@code /forum/c/<slug>} links keep working). A System category
 * ({@code systemKey} set) keeps its Slug, who may start Threads and its Q&amp;A mode, and is never deleted; its name,
 * description, colour and position can be edited.
 */
public final class Category {

    private final UUID id;
    private final String slug;
    private final SystemKey systemKey;
    private final Instant createdAt;
    private CategoryDetails details;
    private Instant updatedAt;
    private long version;

    public Category(
            UUID id,
            String slug,
            CategoryDetails details,
            SystemKey systemKey,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        this.id = id;
        this.slug = slug;
        this.details = details;
        this.systemKey = systemKey;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** A new Category made by an Administrator: never a System category. */
    public static Category create(UUID id, String slug, CategoryDetails details, Instant now) {
        return new Category(id, CategorySlug.of(slug), details, null, now, now, 0);
    }

    /**
     * Replaces the editable fields and answers the changed ones as {@code before}/{@code after} maps (empty when nothing
     * changed). A System category refuses a change of who may start Threads or of the Q&amp;A mode.
     */
    public Changes edit(CategoryDetails next, Instant now) {
        if (system() && (next.whoCanStart() != details.whoCanStart() || next.qaMode() != details.qaMode())) {
            throw new SystemCategoryProtectedException(
                    "A system category keeps who may start threads and its Q&A mode.");
        }
        var before = new LinkedHashMap<String, Object>();
        var after = new LinkedHashMap<String, Object>();
        var old = details.fields();
        next.fields().forEach((name, value) -> {
            var previous = old.get(name);
            if (previous == null ? value != null : !previous.equals(value)) {
                before.put(name, previous);
                after.put(name, value);
            }
        });
        if (!after.isEmpty()) {
            details = next;
            updatedAt = now;
        }
        return new Changes(before, after);
    }

    /** Refuses the deletion of a System category. */
    public void checkDeletable() {
        if (system()) {
            throw new SystemCategoryProtectedException("A system category cannot be deleted.");
        }
    }

    /** The stored version after a successful update. */
    public void stored() {
        version++;
    }

    /** The Slug and every editable field by API name, for an audit entry. */
    public Map<String, Object> auditFields() {
        var fields = new LinkedHashMap<String, Object>();
        fields.put("slug", slug);
        fields.putAll(details.fields());
        return fields;
    }

    public boolean system() {
        return systemKey != null;
    }

    public UUID id() {
        return id;
    }

    public String slug() {
        return slug;
    }

    public CategoryDetails details() {
        return details;
    }

    public SystemKey systemKey() {
        return systemKey;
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

    /** The fields an edit changed: equal key sets, empty when nothing changed. */
    public record Changes(Map<String, Object> before, Map<String, Object> after) {

        public boolean none() {
            return after.isEmpty();
        }
    }
}
