package com.edgefromzero.content.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.topic.FakeTopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.content.topic.domain.TopicName;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BrowsePublicPostsTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private FakePostStore store;
    private FakeTopicStore topics;
    private BrowsePublicPosts browse;

    @BeforeEach
    void setUp() {
        store = new FakePostStore();
        topics = new FakeTopicStore();
        browse = new BrowsePublicPosts(store, topics);
    }

    private Post post(String slug, PostStatus status, int minute, PostContent content, String... topicNames) {
        var published = status == PostStatus.PUBLISHED ? T0.plus(Duration.ofMinutes(minute)) : null;
        var post = new Post(
                UUID.randomUUID(),
                slug,
                content,
                new PostBody("<p>Some words</p>", "Some words"),
                status,
                null,
                published,
                status == PostStatus.SCHEDULED ? T0.plus(Duration.ofDays(1)) : null,
                published,
                published != null,
                null,
                T0,
                T0,
                1);
        store.put(post);
        var linked = topics.findOrCreate(TopicName.forPost(List.of(topicNames)), "it", T0);
        var ids = linked.stream().map(Topic::id).toList();
        topics.replaceForPost(post.id(), ids, T0);
        store.topicLinks.put(post.id(), new HashSet<>(ids));
        return post;
    }

    private static PostContent article(String title) {
        return PostContent.of(title, EXCERPT, "article", null, null, null, null, null);
    }

    private static PostContent gotcha(String title, String errorText) {
        return PostContent.of(title, EXCERPT, "gotcha", errorText, null, null, null, null);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    // --- listTopicPosts

    @Test
    void listTopicPosts_mixedStatuses_listsOnlyPublishedNewestFirstWithTheTopic() {
        post("older", PostStatus.PUBLISHED, 1, article("Older"), "Risk Management", "Python");
        post("newer", PostStatus.PUBLISHED, 2, gotcha("Newer", "KeyError: 'close'"), "risk management!");
        post("draft", PostStatus.DRAFT, 0, article("Draft"), "Risk Management");
        post("gone", PostStatus.UNPUBLISHED, 0, article("Gone"), "Risk Management");
        post("other", PostStatus.PUBLISHED, 3, article("Other"), "Python");

        var page = browse.listTopicPosts("risk-management", 0, 20);

        assertThat(page.topic()).isEqualTo(new TopicView("risk-management", "Risk Management"));
        assertThat(page.items()).extracting(PostSummary::slug).containsExactly("newer", "older");
        assertThat(page.items().get(0).displayTitle()).isEqualTo("KeyError: 'close'");
        assertThat(page.items().get(1).topics())
                .extracting(TopicView::slug)
                .containsExactly("python", "risk-management");
        assertThat(page.total()).isEqualTo(2);
    }

    @Test
    void listTopicPosts_pageOf25_readsPostsCountAndTopicsOnce() {
        for (var i = 0; i < 30; i++) {
            post("post-" + i, PostStatus.PUBLISHED, i, article("Post " + i), "Risk");
        }

        var page = browse.listTopicPosts("risk", 0, 25);

        assertThat(page.items()).hasSize(25);
        assertThat(page.total()).isEqualTo(30);
        assertThat(store.publishedCalls).isEqualTo(2);
        assertThat(topics.topicsOfCalls).isEqualTo(1);
        assertThat(browse.listTopicPosts("risk", 5, 25).items()).isEmpty();
    }

    @Test
    void listTopicPosts_unknownOrNothingPublished_isNotFound() {
        post("draft", PostStatus.DRAFT, 0, article("Draft"), "Secret Plans");
        post("review", PostStatus.IN_REVIEW, 0, article("Review"), "Secret Plans");
        post("later", PostStatus.SCHEDULED, 0, article("Later"), "Secret Plans");
        post("gone", PostStatus.UNPUBLISHED, 0, article("Gone"), "Secret Plans");

        assertCode(() -> browse.listTopicPosts("secret-plans", 0, 20), CommonErrorCode.NOT_FOUND);
        assertCode(() -> browse.listTopicPosts("missing", 0, 20), CommonErrorCode.NOT_FOUND);
    }

    @Test
    void listTopicPosts_pagingOutOfBounds_isValidationFailed() {
        post("one", PostStatus.PUBLISHED, 1, article("One"), "Risk");

        for (var bad : List.of(new int[] {-1, 20}, new int[] {0, 0}, new int[] {0, 101})) {
            assertCode(() -> browse.listTopicPosts("risk", bad[0], bad[1]), CommonErrorCode.VALIDATION_FAILED);
        }
    }

    // --- listGotchas

    @Test
    void listGotchas_gotchaAndArticle_listsPublishedGotchasTitledWithTheirErrorText() {
        post("article", PostStatus.PUBLISHED, 1, article("An article"), "Python");
        post("old", PostStatus.PUBLISHED, 2, gotcha("Old title", "ValueError: <b>x</b>"), "Python");
        post("new", PostStatus.PUBLISHED, 3, gotcha("New title", "KeyError: 'close'"), "Python");
        post("draft", PostStatus.DRAFT, 0, gotcha("Draft title", "Hidden error"), "Python");

        var page = browse.listGotchas(0, 20);

        assertThat(page.items())
                .containsExactly(
                        new GotchaEntry("new", "KeyError: 'close'", EXCERPT, T0.plus(Duration.ofMinutes(3))),
                        new GotchaEntry("old", "ValueError: <b>x</b>", EXCERPT, T0.plus(Duration.ofMinutes(2))));
        assertThat(page.total()).isEqualTo(2);
        assertThat(store.publishedCalls).isEqualTo(2);
    }

    @Test
    void listGotchas_noneOrPagingOutOfBounds_isEmptyOrValidationFailed() {
        assertThat(browse.listGotchas(0, 20).items()).isEmpty();
        assertThat(browse.listGotchas(0, 20).total()).isZero();
        for (var bad : List.of(new int[] {-1, 20}, new int[] {0, 0}, new int[] {0, 101})) {
            assertCode(() -> browse.listGotchas(bad[0], bad[1]), CommonErrorCode.VALIDATION_FAILED);
        }
    }
}
