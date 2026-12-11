package com.edgefromzero.forum.discussion.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.forum.thread.domain.Pinned;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadRejectedException;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiscussionPostTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    // --- the first post

    @Test
    void firstPostHtml_excerptEscaped_thenTheLinkToThePost() {
        var html = DiscussionPost.firstPostHtml("  Risk <1 % & \"sleep\" well  ", "risk-per-trade");

        assertThat(html)
                .isEqualTo("<p>Risk &lt;1 % &amp; &quot;sleep&quot; well</p>"
                        + "<p><a href=\"/posts/risk-per-trade/\">Read the post</a></p>");
    }

    @Test
    void firstPostHtml_noExcerpt_isTheLinkAlone() {
        assertThat(DiscussionPost.firstPostHtml(null, "a"))
                .isEqualTo("<p></p><p><a href=\"/posts/a/\">Read the post</a></p>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Risk", "risk/../x", "-risk", "risk-", "risk--x"})
    void postPath_notASlug_isRefused(String slug) {
        assertThatThrownBy(() -> DiscussionPost.postPath(slug)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void postPath_null_isRefused() {
        assertThatThrownBy(() -> DiscussionPost.postPath(null)).isInstanceOf(IllegalArgumentException.class);
    }

    // --- relink

    @Test
    void relinked_pointsEveryPostLinkAtTheNewSlug_andKeepsTheRest() {
        var html = "<p>Edited by a moderator</p><p><a href=\"/posts/old-slug/\" rel=\"nofollow\">Read the post</a>"
                + " <a href=\"https://example.com\">elsewhere</a></p>";

        assertThat(DiscussionPost.relinked(html, "new-slug"))
                .contains(
                        "<p>Edited by a moderator</p><p><a href=\"/posts/new-slug/\" rel=\"nofollow\">Read the post</a>"
                                + " <a href=\"https://example.com\">elsewhere</a></p>");
    }

    @Test
    void relinked_alreadyThereOrNoLink_isEmpty() {
        assertThat(DiscussionPost.relinked(DiscussionPost.firstPostHtml("Text", "same"), "same"))
                .isEmpty();
        assertThat(DiscussionPost.relinked("<p>No link left</p>", "new")).isEmpty();
    }

    @Test
    void relinked_slugWithReplacementCharacters_isTakenLiterally() {
        assertThat(DiscussionPost.relinked("<a href=\"/posts/a/\">x</a>", "b-2"))
                .contains("<a href=\"/posts/b-2/\">x</a>");
    }

    // --- the system Thread (ThreadContent.discussion, Thread.startDiscussion, rewriteFirstPost)

    @Test
    void discussionContent_shortTitle_isAccepted_andNormalised() {
        var content = ThreadContent.discussion("  Q3\n review ", "<p>x</p>", "x");

        assertThat(content.title()).isEqualTo("Q3 review");
        assertThat(content.slug()).isEqualTo("q3-review");
    }

    @Test
    void discussionContent_blankOrTooLongTitle_orNoText_isRefused() {
        assertThatThrownBy(() -> ThreadContent.discussion("  ", "<p>x</p>", "x"))
                .isInstanceOf(ThreadRejectedException.class);
        assertThatThrownBy(() -> ThreadContent.discussion(null, "<p>x</p>", "x"))
                .isInstanceOf(ThreadRejectedException.class);
        assertThatThrownBy(() -> ThreadContent.discussion("x".repeat(121), "<p>x</p>", "x"))
                .isInstanceOf(ThreadRejectedException.class);
        assertThatThrownBy(() -> ThreadContent.discussion("Q3 review", "<p></p>", " "))
                .isInstanceOf(ThreadRejectedException.class);
    }

    @Test
    void startDiscussion_isAVisibleSystemThreadOfThePost() {
        var postId = UUID.randomUUID();
        var category = UUID.randomUUID();
        var content = ThreadContent.discussion("Q3 review", "<p>x</p>", "x");

        var thread = Thread.startDiscussion(UUID.randomUUID(), 7, category, postId, content, NOW);

        assertThat(thread.authorId()).isNull();
        assertThat(thread.discussion()).isTrue();
        assertThat(thread.activity().postId()).isEqualTo(postId);
        assertThat(thread.activity().status()).isEqualTo(ThreadStatus.VISIBLE);
        assertThat(thread.activity().pinned()).isEqualTo(Pinned.NONE);
        assertThat(thread.activity().locked()).isFalse();
        assertThat(thread.activity().lastReplyAt()).isEqualTo(NOW);
        assertThat(thread.slug()).isEqualTo("q3-review");
        assertThat(thread.categoryId()).isEqualTo(category);
        assertThat(thread.number()).isEqualTo(7);
    }

    @Test
    void startDiscussion_withoutPost_isRefused() {
        var content = ThreadContent.discussion("Q3 review", "<p>x</p>", "x");

        assertThatThrownBy(() -> Thread.startDiscussion(UUID.randomUUID(), 1, UUID.randomUUID(), null, content, NOW))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void rewriteFirstPost_keepsTitleSlugAndEditedMarker() {
        var content = ThreadContent.discussion("Q3 review", "<p>old</p>", "old");
        var thread = Thread.startDiscussion(UUID.randomUUID(), 1, UUID.randomUUID(), UUID.randomUUID(), content, NOW);
        var later = NOW.plusSeconds(60);

        thread.rewriteFirstPost("<p>new</p>", "new", later);

        assertThat(thread.content().bodyHtml()).isEqualTo("<p>new</p>");
        assertThat(thread.content().bodyText()).isEqualTo("new");
        assertThat(thread.content().title()).isEqualTo("Q3 review");
        assertThat(thread.slug()).isEqualTo("q3-review");
        assertThat(thread.editedAt()).isNull();
        assertThat(thread.updatedAt()).isEqualTo(later);
    }
}
