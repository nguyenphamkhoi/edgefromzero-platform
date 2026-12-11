package com.edgefromzero.forum.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edgefromzero.forum.antispam.FakeForumImageStore;
import com.edgefromzero.forum.antispam.application.ForumImageExport;
import com.edgefromzero.forum.antispam.application.ForumImageStore;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.ReactionExport;
import com.edgefromzero.forum.readtracking.FakeMemberActivityStore;
import com.edgefromzero.forum.readtracking.FakeReadStateStore;
import com.edgefromzero.forum.readtracking.application.MemberActivityStore;
import com.edgefromzero.forum.readtracking.application.ReadStateStore;
import com.edgefromzero.forum.readtracking.application.ReadTrackingExport;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.application.ReplyExport;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.report.application.ReportExport;
import com.edgefromzero.forum.report.application.ReportStore;
import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportStatus;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import com.edgefromzero.forum.subscription.FakeSubscriptionStore;
import com.edgefromzero.forum.subscription.application.ForumSettings;
import com.edgefromzero.forum.subscription.application.SubscriptionExport;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ThreadExport;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ForumDataExporterTest {

    @Test
    void export_member_isTheirThreadsRepliesSubscriptionsSettingsReactionsReadTrackingReportsAndImagesWithoutFiles() {
        var store = new FakeThreadStore();
        var member = UUID.randomUUID();
        var at = Instant.parse("2026-12-11T10:00:00Z");
        store.put(Thread.start(
                UUID.randomUUID(),
                1,
                UUID.randomUUID(),
                member,
                ThreadContent.of("My first thread", "<p>t</p>", "t"),
                at));
        store.put(Thread.start(
                UUID.randomUUID(),
                2,
                UUID.randomUUID(),
                UUID.randomUUID(),
                ThreadContent.of("Not mine at all", "<p>x</p>", "x"),
                at));
        var replies = new FakeReplyStore();
        var threadId = UUID.randomUUID();
        replies.put(Reply.post(UUID.randomUUID(), threadId, 1, member, null, ReplyBody.of("<p>r</p>", "r"), at));
        var gone = Reply.post(UUID.randomUUID(), threadId, 2, member, null, ReplyBody.of("<p>g</p>", "g"), at);
        gone.deleteBy(member, at);
        replies.put(gone);
        replies.put(
                Reply.post(UUID.randomUUID(), threadId, 3, UUID.randomUUID(), null, ReplyBody.of("<p>o</p>", "o"), at));
        var subscriptions = new FakeSubscriptionStore();
        subscriptions.saveAutoWatch(member, false, at);
        var readStates = new FakeReadStateStore();
        readStates.threads.put(1L, new ReadStateStore.SeenThread(threadId, 3));
        readStates.advance(member, threadId, 2, at);
        readStates.advance(UUID.randomUUID(), threadId, 3, at);
        var activity = new FakeMemberActivityStore();
        activity.recordVisit(member, LocalDate.of(2026, 12, 11));
        activity.countReadingMinute(member, at, at.minusSeconds(60));
        var reports = mock(ReportStore.class);
        var filed = new ReportStore.ExportedReport(
                ReportTargetType.REPLY, ReportReason.OTHER, "Off-site link", ReportStatus.OPEN, at);
        when(reports.filedBy(member)).thenReturn(List.of(filed));
        var images = new FakeForumImageStore();
        images.insert(new ForumImageStore.ForumImage(
                UUID.randomUUID(), member, "public/forum/2026/a.png", 1200, 640, 480, at));
        images.insert(new ForumImageStore.ForumImage(
                UUID.randomUUID(), UUID.randomUUID(), "public/forum/2026/b.png", 900, 10, 10, at));
        var exporter = new ForumDataExporter(
                new ThreadExport(store),
                new ReplyExport(replies),
                new SubscriptionExport(subscriptions),
                new ReactionExport(new FakeReactionStore()),
                new ReadTrackingExport(readStates, activity),
                new ReportExport(reports),
                new ForumImageExport(images));

        var part = exporter.export(member);

        assertThat(exporter.section()).isEqualTo("forum");
        assertThat(part.data())
                .isEqualTo(Map.of(
                        "threads",
                        List.of(new ThreadStore.ExportedThread(1, "My first thread", "category", "t", at)),
                        "replies",
                        List.of(new ReplyStore.ExportedReply(1, 1, "r", at)),
                        "subscriptions",
                        List.of(),
                        "settings",
                        new ForumSettings.ForumSettingsView(false),
                        "reactions",
                        List.of(),
                        "activity",
                        new MemberActivityStore.ExportedActivity(1, 1, LocalDate.of(2026, 12, 11)),
                        "readThreads",
                        List.of(new ReadStateStore.ExportedReadThread(1, 2)),
                        "reports",
                        List.of(filed),
                        "images",
                        List.of(new ForumImageStore.ExportedImage("/media/forum/2026/a.png", 1200, 640, 480, at))));
        assertThat(part.files()).isEmpty();
    }

    @Test
    void export_memberWithoutVisits_hasNullActivityAndNoReadThreads() {
        var exporter = new ForumDataExporter(
                new ThreadExport(new FakeThreadStore()),
                new ReplyExport(new FakeReplyStore()),
                new SubscriptionExport(new FakeSubscriptionStore()),
                new ReactionExport(new FakeReactionStore()),
                new ReadTrackingExport(new FakeReadStateStore(), new FakeMemberActivityStore()),
                new ReportExport(mock(ReportStore.class)),
                new ForumImageExport(new FakeForumImageStore()));

        var expected = new HashMap<String, Object>();
        expected.put("threads", List.of());
        expected.put("replies", List.of());
        expected.put("subscriptions", List.of());
        expected.put("settings", new ForumSettings.ForumSettingsView(Subscriptions.AUTO_WATCH_DEFAULT));
        expected.put("reactions", List.of());
        expected.put("activity", null);
        expected.put("readThreads", List.of());
        expected.put("reports", List.of());
        expected.put("images", List.of());
        assertThat(exporter.export(UUID.randomUUID()).data()).isEqualTo(expected);
    }
}
