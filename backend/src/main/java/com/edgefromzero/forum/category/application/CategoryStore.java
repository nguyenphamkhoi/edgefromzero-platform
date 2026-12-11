package com.edgefromzero.forum.category.application;

import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.SystemKey;
import java.util.List;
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

    /** Deletes a Category; false when it was already gone. */
    boolean delete(UUID id);
}
