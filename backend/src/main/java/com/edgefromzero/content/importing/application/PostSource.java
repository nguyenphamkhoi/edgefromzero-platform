package com.edgefromzero.content.importing.application;

import com.edgefromzero.content.importing.domain.BundleImages;
import java.util.List;

/**
 * One post of the Import bundle (decision 6): its Slug (the folder name), the raw frontmatter text, the built page and
 * the images it declares.
 */
public record PostSource(String slug, String frontmatter, String html, List<BundleImages.Image> images) {

    public PostSource {
        images = images == null ? List.of() : List.copyOf(images);
    }
}
