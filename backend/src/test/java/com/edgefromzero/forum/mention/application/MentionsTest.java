package com.edgefromzero.forum.mention.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizedHtml;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.mention.FakeMentionStore;
import com.edgefromzero.forum.mention.domain.MentionTarget;
import com.edgefromzero.forum.subscription.FakeSubscriptionStore;
import com.edgefromzero.forum.subscription.application.RecipientPicker;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** FRM-05's Mention step with the directory, the store and the subscriptions as fakes. */
class MentionsTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final HtmlSanitizer sanitizer = new HtmlSanitizer();
    private FakeMemberDirectory members;
    private FakeMentionStore store;
    private FakeSubscriptionStore subscriptions;
    private OutboxPublisher outbox;
    private Mentions mentions;
    private final UUID threadId = UUID.randomUUID();
    private final UUID categoryId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        members = new FakeMemberDirectory();
        store = new FakeMentionStore();
        subscriptions = new FakeSubscriptionStore();
        outbox = mock(OutboxPublisher.class);
        mentions = new Mentions(
                store, members, new RecipientPicker(subscriptions), outbox, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private UUID member(String handle) {
        var id = UUID.randomUUID();
        members.add(id, handle);
        return id;
    }

    private SanitizedHtml clean(String html) {
        return sanitizer.sanitize(html, SanitizerPolicy.FORUM);
    }

    @Test
    void link_noTokens_asksTheDirectoryNothingAndKeepsTheBody() {
        var clean = clean("<p>No one named, mail me at ada@example.com</p>");

        var linked = mentions.link(clean);

        assertThat(linked.html()).isEqualTo(clean.html());
        assertThat(linked.text()).isEqualTo(clean.text());
        assertThat(linked.linkedIds()).isEmpty();
        assertThat(members.handleCalls).isZero();
    }

    @Test
    void link_knownAndUnknownHandles_linksTheKnownInDocumentOrder() {
        var ada = member("ada");
        var bob = member("bob");

        var linked = mentions.link(clean("<p>@Bob, @ghost and @ada; again @bob</p><pre><code>@ada</code></pre>"));

        assertThat(linked.linkedIds()).containsExactly(bob, ada);
        assertThat(linked.html())
                .contains("<a data-mention=\"\" href=\"/members/bob\"")
                .contains("@ghost and")
                .contains("<pre><code>@ada</code></pre>");
        assertThat(members.handleCalls).isEqualTo(1);
    }

    @Test
    void link_elevenMembers_linksTheFirstTenAndLeavesTheLastAsText() {
        var ids = new ArrayList<UUID>();
        for (var i = 1; i <= 11; i++) {
            ids.add(member("user" + i));
        }
        var text = IntStream.rangeClosed(1, 11).mapToObj(i -> "@user" + i).collect(Collectors.joining(" "));

        var linked = mentions.link(clean("<p>" + text + "</p>"));

        assertThat(linked.linkedIds()).containsExactlyElementsOf(ids.subList(0, 10));
        assertThat(linked.html()).doesNotContain("/members/user11").endsWith(" @user11</p>");
    }

    @Test
    void link_manyUnknownHandlesFirst_asksAgainUntilItFindsKnownOnes() {
        var late = member("known_late");
        var text = IntStream.range(0, Mentions.LOOKUP_CHUNK + 5)
                        .mapToObj(i -> "@nobody" + i)
                        .collect(Collectors.joining(" "))
                + " @known_late";

        var linked = mentions.link(clean("<p>" + text + "</p>"));

        assertThat(linked.linkedIds()).containsExactly(late);
        assertThat(members.handleCalls).isEqualTo(2);
    }

    @Test
    void link_forgedAnchor_namesOnlyTheMemberItsTextMentions() {
        var ada = member("ada");
        member("admin");

        var linked = mentions.link(clean("<p><a data-mention href=\"/members/admin\">@ada</a>"
                + " <a data-mention href=\"/members/admin\">click</a></p>"));

        assertThat(linked.linkedIds()).containsExactly(ada);
        assertThat(linked.html()).doesNotContain("/members/admin").contains("click");
    }

    @Test
    void record_newPost_recordsAllButTheAuthorAndPublishesOnce() {
        var author = member("author");
        var ada = member("ada");

        var mentioned = mentions.record(MentionedPost.firstPost(threadId, categoryId, author), List.of(author, ada));

        assertThat(mentioned).containsExactly(ada);
        assertThat(store.of(MentionTarget.THREAD, threadId)).containsExactly(ada);
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("forum"), eq(MentionEvents.MENTIONED), eq(1), payload.capture());
        assertThat(payload.getValue())
                .isEqualTo(new MentionEvents.MemberMentioned(threadId, null, null, author, List.of(ada)));
    }

    @Test
    void record_threadRowNormalOverridesACategoryMute() {
        var author = member("author");
        var ada = member("ada");
        var bob = member("bob");
        subscriptions.save(ada, TargetType.CATEGORY, categoryId, WatchLevel.MUTED, NOW);
        subscriptions.save(ada, TargetType.THREAD, threadId, WatchLevel.NORMAL, NOW);
        subscriptions.save(bob, TargetType.CATEGORY, categoryId, WatchLevel.MUTED, NOW);

        mentions.record(MentionedPost.firstPost(threadId, categoryId, author), List.of(ada, bob));

        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("forum"), eq(MentionEvents.MENTIONED), eq(1), payload.capture());
        assertThat(((MentionEvents.MemberMentioned) payload.getValue()).mentionedUserIds())
                .containsExactly(ada);
    }

    @Test
    void record_nothingNew_publishesNothing() {
        var author = member("author");
        var ada = member("ada");
        var post = MentionedPost.reply(threadId, categoryId, UUID.randomUUID(), 3, author);
        mentions.record(post, List.of(ada));
        org.mockito.Mockito.clearInvocations(outbox);

        mentions.record(post, List.of(ada));
        mentions.record(post, List.of(author));

        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
        assertThat(store.of(MentionTarget.REPLY, post.replyId())).isEmpty();
    }

    @Test
    void mentionedPost_replyWithoutNumber_isAProgrammingError() {
        assertThatThrownBy(() -> new MentionedPost(threadId, categoryId, UUID.randomUUID(), null, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
