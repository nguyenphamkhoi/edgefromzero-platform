package com.edgefromzero.forum.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.ReactionExport;
import com.edgefromzero.forum.reply.FakeReplyStore;
import com.edgefromzero.forum.reply.application.ReplyExport;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.subscription.FakeSubscriptionStore;
import com.edgefromzero.forum.subscription.application.ForumSettings;
import com.edgefromzero.forum.subscription.application.SubscriptionExport;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.forum.thread.application.ThreadExport;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ForumDataExporterTest {

    @Test
    void export_member_isTheirThreadsRepliesSubscriptionsSettingsAndReactionsWithoutFiles() {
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
        var exporter = new ForumDataExporter(
                new ThreadExport(store),
                new ReplyExport(replies),
                new SubscriptionExport(subscriptions),
                new ReactionExport(new FakeReactionStore()));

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
                        List.of()));
        assertThat(part.files()).isEmpty();
    }
}
