package com.edgefromzero.content.progress.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Member's Reading progress for their data export (CMS-14, Phase 2 decision 33): each Post they marked read, by Slug,
 * with the time, oldest first; rows of a Post unpublished since are included (they are still the Member's data).
 */
@Service
public class ReadingProgressExport {

    /** One read Post as the export lists it. */
    public record ExportedReadingProgress(String postSlug, Instant readAt) {}

    private final ReadingProgressStore store;

    public ReadingProgressExport(ReadingProgressStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedReadingProgress> progressOf(UUID member) {
        return store.allOf(member);
    }
}
