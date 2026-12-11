package com.edgefromzero.forum.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.forum.reply.application.ReplyExport;
import com.edgefromzero.forum.thread.application.ThreadExport;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The forum section of a data export (IDN-12, Phase 2 decision 33): {@code {"threads": [...], "replies": [...]}} with
 * each Thread the member started (number, title, Category Slug, body text, creation) and each Reply they wrote that is not
 * deleted (Thread number, Reply number, body text, creation), oldest first. Later features add their parts. Reads only.
 */
@Component
public class ForumDataExporter implements PersonalDataExporter {

    public static final String SECTION = "forum";

    private final ThreadExport threads;
    private final ReplyExport replies;

    ForumDataExporter(ThreadExport threads, ReplyExport replies) {
        this.threads = threads;
        this.replies = replies;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.of(Map.of("threads", threads.threadsOf(userId), "replies", replies.repliesOf(userId)));
    }
}
