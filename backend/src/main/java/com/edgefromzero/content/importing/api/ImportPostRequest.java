package com.edgefromzero.content.importing.api;

import com.edgefromzero.content.importing.application.PostSource;
import com.edgefromzero.content.importing.domain.BundleImages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The {@code post} part of {@code POST /api/v1/admin/content/import/posts}: one post of the Import bundle (decision 6).
 * The frontmatter is at most 20 000 characters, the built page 2 MB, the image list 50 entries.
 */
record ImportPostRequest(
        @NotNull @Size(max = 80) String slug,
        @NotNull @Size(max = 20_000) String frontmatter,
        @NotNull @Size(max = 2 * 1024 * 1024) String html,
        @NotNull @Size(max = 50) List<@Valid @NotNull BundleImage> images) {

    /** An image the post declares: its file name in the request, its path in the old site, its SHA-256 and size. */
    record BundleImage(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Size(max = 500) String ref,
            @NotBlank @Size(max = 64) String sha256,
            @PositiveOrZero long bytes) {}

    PostSource toSource() {
        return new PostSource(
                slug,
                frontmatter,
                html,
                images.stream()
                        .map(image -> new BundleImages.Image(image.name(), image.ref(), image.sha256(), image.bytes()))
                        .toList());
    }
}
