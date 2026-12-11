package com.edgefromzero.content.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.content.post.application.PostExport;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The content section of a data export (IDN-12, Phase 2 decision 33): {@code {"posts": [...]}} with each Post the member
 * wrote (id, slug, title, Excerpt, Kind, body HTML, status, dates), oldest first. Reads only.
 */
@Component
public class ContentDataExporter implements PersonalDataExporter {

    public static final String SECTION = "content";

    private final PostExport posts;

    ContentDataExporter(PostExport posts) {
        this.posts = posts;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.of(Map.of("posts", posts.postsOf(userId)));
    }
}
