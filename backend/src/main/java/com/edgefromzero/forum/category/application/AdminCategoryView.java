package com.edgefromzero.forum.category.application;

import com.edgefromzero.forum.category.domain.WhoCanStart;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A Category as Administrators see it: the public fields plus {@code position} and the {@code version} to edit. */
public record AdminCategoryView(
        UUID id,
        String slug,
        String name,
        @Nullable String description,
        String colour,
        WhoCanStart whoCanStart,
        boolean qaMode,
        boolean system,
        long threadCount,
        @Nullable LatestThread latest,
        int position,
        long version) {}
