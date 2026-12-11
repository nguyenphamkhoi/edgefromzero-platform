package com.edgefromzero.content.post.application;

import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * An uploaded Post image (CMS-07): {@code key} is the storage key a Cover takes ({@code public/content/…}), {@code url}
 * the public address a body's {@code <img src>} takes ({@code /media/content/…}); {@code alt} the text given at upload.
 */
public record PostImageView(
        UUID id,
        String key,
        String url,
        int width,
        int height,
        long bytes,
        @Nullable String alt,
        Instant createdAt) {}
