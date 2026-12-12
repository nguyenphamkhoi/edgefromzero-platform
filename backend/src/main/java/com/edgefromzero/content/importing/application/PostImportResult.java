package com.edgefromzero.content.importing.application;

import com.edgefromzero.content.importing.domain.ImportOutcome;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The outcome for one post of the bundle. {@code postId} is the stored Post's id (null on a dry run of a new Post and on
 * a refusal before the Post was found); {@code reasons} explain a {@code REFUSED} or {@code DRAFTED} outcome;
 * {@code topics} lists each Topic name with its Slug.
 */
public record PostImportResult(
        String slug,
        ImportOutcome outcome,
        @Nullable UUID postId,
        List<String> reasons,
        List<String> warnings,
        List<ImportedTopic> topics) {}
