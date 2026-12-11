package com.edgefromzero.forum.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.forum.thread.application.ThreadExport;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The forum section of a data export (IDN-12, Phase 2 decision 33): {@code {"threads": [...]}} with each Thread the
 * member started (number, title, Category Slug, body text, creation), oldest first. Later features add their parts.
 * Reads only.
 */
@Component
public class ForumDataExporter implements PersonalDataExporter {

    public static final String SECTION = "forum";

    private final ThreadExport threads;

    ForumDataExporter(ThreadExport threads) {
        this.threads = threads;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.of(Map.of("threads", threads.threadsOf(userId)));
    }
}
