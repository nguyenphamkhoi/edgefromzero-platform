package com.edgefromzero.forum.category.application;

import com.edgefromzero.forum.category.domain.WhoCanStart;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Category on the public {@code /forum} list: no staff data. {@code latest} is absent while the Category has no
 * visible Thread (left out rather than null, so the generated schema keeps its fields).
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
        @JsonInclude(JsonInclude.Include.NON_NULL) LatestThread latest) {}
