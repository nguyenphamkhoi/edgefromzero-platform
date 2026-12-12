package com.edgefromzero.forum.category.application;

import com.edgefromzero.forum.category.domain.WhoCanStart;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Category on the public {@code /forum} list: no staff data. {@code latest} is null while the Category has no
 * visible Thread.
 */
public record CategoryView(
        UUID id,
        String slug,
        String name,
        @Nullable String description,
        String colour,
        WhoCanStart whoCanStart,
        boolean qaMode,
        boolean system,
        long threadCount,
        @Nullable LatestThread latest) {}
