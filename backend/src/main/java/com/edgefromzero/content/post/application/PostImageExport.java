package com.edgefromzero.content.post.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member's uploaded Post images for their data export (CMS-07, decision 33): the data only; the files stay public. */
@Service
public class PostImageExport {

    /** One uploaded image as the export lists it. */
    public record ExportedImage(String key, String alt, long bytes, Instant uploadedAt) {}

    private final PostImageStore images;

    public PostImageExport(PostImageStore images) {
        this.images = images;
    }

    @Transactional(readOnly = true)
    public List<ExportedImage> imagesOf(UUID userId) {
        return images.uploadedBy(userId).stream()
                .map(image -> new ExportedImage(image.fileKey(), image.alt(), image.bytes(), image.createdAt()))
                .toList();
    }
}
