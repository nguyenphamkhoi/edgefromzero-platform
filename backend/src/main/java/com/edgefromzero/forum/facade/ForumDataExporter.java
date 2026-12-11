package com.edgefromzero.forum.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.forum.reply.application.ReplyExport;
import com.edgefromzero.forum.subscription.application.SubscriptionExport;
import com.edgefromzero.forum.thread.application.ThreadExport;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The forum section of a data export (IDN-12, Phase 2 decision 33): {@code {"threads": [...], "replies": [...],
 * "subscriptions": [...], "settings": {...}}} with each Thread the member started (number, title, Category Slug, body
 * text, creation) and each Reply they wrote that is not deleted (Thread number, Reply number, body text, creation), oldest
 * first; their Watch levels (target type, Thread number or Category Slug, level, last change) and their forum settings
 * (FRM-10). Later features add their parts. Reads only.
 */
@Component
public class ForumDataExporter implements PersonalDataExporter {

    public static final String SECTION = "forum";

    private final ThreadExport threads;
    private final ReplyExport replies;
    private final SubscriptionExport subscriptions;

    ForumDataExporter(ThreadExport threads, ReplyExport replies, SubscriptionExport subscriptions) {
        this.threads = threads;
        this.replies = replies;
        this.subscriptions = subscriptions;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.of(Map.of(
                "threads",
                threads.threadsOf(userId),
                "replies",
                replies.repliesOf(userId),
                "subscriptions",
                subscriptions.subscriptionsOf(userId),
                "settings",
                subscriptions.settingsOf(userId)));
    }
}
