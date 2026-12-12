package com.edgefromzero.forum.category.application;

import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.SystemKey;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code forum.categories}. */
public interface CategoryStore {

    /** Every Category by {@code position}, then name. */
    List<Category> findAll();

    Optional<Category> findById(UUID id);

    /** True when a Category holds {@code slug}. */
    boolean slugTaken(String slug);

    /**
     * The System category of {@code key}; a missing one is a broken installation, so this fails fast with an
     * {@link IllegalStateException} (wrapped by the repository's exception translation) instead of answering empty
     * (CMS-08 creates the Discussion threads in it; its subscriber then ends in a dead letter, not a silent skip).
     */
    Category systemCategory(SystemKey key);

    /** Throws {@link CategorySlugTakenException} when {@code categories_slug_uq} refuses the Slug. */
    void insert(Category category, String actor);

    /**
     * Writes the editable fields only when the stored version is {@code expectedVersion}, and raises the version by one;
     * false when it is not (another edit won, or the Category is gone).
     */
    boolean update(Category category, long expectedVersion, String actor);

    /**
     * Deletes a Category; false when it was already gone. Throws {@link CategoryNotEmptyException} when a Thread still
     * points at it (a Thread started meanwhile).
     */
    boolean delete(UUID id);

    /** True when any Thread, whatever its status, belongs to the Category. */
    boolean hasThreads(UUID id);

    /**
     * The visible Threads of every Category that has one, in one query: their count and the most recently active one
     * (FRM-03). A Category without a visible Thread is absent.
     */
    Map<UUID, Activity> activity();

    /** The visible Threads of a Category: how many, and the most recently active one. */
    record Activity(long threadCount, LatestThread latest) {}
}
