package com.edgefromzero.forum.category;

import com.edgefromzero.forum.category.application.CategorySlugTakenException;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.SystemKey;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@code forum.categories} in memory; rows are copied in and out like a database would. */
public class FakeCategoryStore implements CategoryStore {

    private final Map<UUID, Category> rows = new LinkedHashMap<>();
    /** When set, the next insert loses a concurrent race for its Slug. */
    public boolean loseNextSlugRace;
    /** When set, the next update loses a concurrent edit. */
    public boolean loseNextUpdate;

    public int writes;

    public void put(Category category) {
        rows.put(category.id(), copy(category));
    }

    public Optional<Category> row(UUID id) {
        return Optional.ofNullable(rows.get(id)).map(FakeCategoryStore::copy);
    }

    @Override
    public List<Category> findAll() {
        return rows.values().stream()
                .sorted(Comparator.comparingInt((Category c) -> c.details().position())
                        .thenComparing(c -> c.details().name()))
                .map(FakeCategoryStore::copy)
                .toList();
    }

    @Override
    public Optional<Category> findById(UUID id) {
        return row(id);
    }

    @Override
    public boolean slugTaken(String slug) {
        return rows.values().stream().anyMatch(c -> c.slug().equals(slug));
    }

    @Override
    public Category systemCategory(SystemKey key) {
        return rows.values().stream()
                .filter(c -> c.systemKey() == key)
                .findFirst()
                .map(FakeCategoryStore::copy)
                .orElseThrow(() -> new IllegalStateException("The system category " + key + " is missing"));
    }

    @Override
    public void insert(Category category, String actor) {
        if (loseNextSlugRace) {
            loseNextSlugRace = false;
            throw new CategorySlugTakenException(new IllegalStateException("categories_slug_uq"));
        }
        writes++;
        rows.put(category.id(), copy(category));
    }

    @Override
    public boolean update(Category category, long expectedVersion, String actor) {
        var stored = rows.get(category.id());
        if (loseNextUpdate || stored == null || stored.version() != expectedVersion) {
            loseNextUpdate = false;
            return false;
        }
        writes++;
        rows.put(
                category.id(),
                new Category(
                        category.id(),
                        stored.slug(),
                        category.details(),
                        stored.systemKey(),
                        stored.createdAt(),
                        category.updatedAt(),
                        expectedVersion + 1));
        return true;
    }

    @Override
    public boolean delete(UUID id) {
        writes++;
        return rows.remove(id) != null;
    }

    private static Category copy(Category c) {
        return new Category(c.id(), c.slug(), c.details(), c.systemKey(), c.createdAt(), c.updatedAt(), c.version());
    }
}
