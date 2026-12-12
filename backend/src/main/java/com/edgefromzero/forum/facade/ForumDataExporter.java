package com.edgefromzero.forum.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.forum.antispam.application.ForumImageExport;
import com.edgefromzero.forum.reaction.application.ReactionExport;
import com.edgefromzero.forum.readtracking.application.ReadTrackingExport;
import com.edgefromzero.forum.reply.application.ReplyExport;
import com.edgefromzero.forum.report.application.ReportExport;
import com.edgefromzero.forum.subscription.application.SubscriptionExport;
import com.edgefromzero.forum.thread.application.ThreadExport;
import java.util.HashMap;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The forum section of a data export (IDN-12, Phase 2 decision 33): {@code {"threads": [...], "replies": [...],
 * "subscriptions": [...], "settings": {...}, "reactions": [...], "activity": {...}, "readThreads": [...], "reports":
 * [...], "images": [...]}} with each Thread the member started (number, title, Category Slug, body text, creation) and each Reply they
 * wrote that is not deleted (Thread number, Reply number, body text, creation), oldest first; their Watch levels (target
 * type, Thread number or Category Slug, level, last change) and their forum settings (FRM-10); each Reaction they put
 * (target type, Thread number, Reply number or null, kind, creation; FRM-06), oldest first; their visit data (days
 * visited, reading minutes, last seen day; null without any visit) and read positions (Thread number, last read Reply
 * number; FRM-15); the Reports they filed (target type, reason, text, status, creation; FRM-12); the Forum images they
 * uploaded (public address, bytes, width, height, upload time; FRM-14), oldest first. Later features add their parts. Reads only.
 */
@Component
public class ForumDataExporter implements PersonalDataExporter {

    public static final String SECTION = "forum";

    private final ThreadExport threads;
    private final ReplyExport replies;
    private final SubscriptionExport subscriptions;
    private final ReactionExport reactions;
    private final ReadTrackingExport reads;
    private final ReportExport reports;
    private final ForumImageExport images;

    ForumDataExporter(
            ThreadExport threads,
            ReplyExport replies,
            SubscriptionExport subscriptions,
            ReactionExport reactions,
            ReadTrackingExport reads,
            ReportExport reports,
            ForumImageExport images) {
        this.threads = threads;
        this.replies = replies;
        this.subscriptions = subscriptions;
        this.reactions = reactions;
        this.reads = reads;
        this.reports = reports;
        this.images = images;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        var data = new HashMap<String, Object>();
        data.put("threads", threads.threadsOf(userId));
        data.put("replies", replies.repliesOf(userId));
        data.put("subscriptions", subscriptions.subscriptionsOf(userId));
        data.put("settings", subscriptions.settingsOf(userId));
        data.put("reactions", reactions.reactionsOf(userId));
        data.put("activity", reads.activityOf(userId));
        data.put("readThreads", reads.readThreadsOf(userId));
        data.put("reports", reports.reportsOf(userId));
        data.put("images", images.imagesOf(userId));
        return ExportPart.of(data);
    }
}
