package com.edgefromzero.content.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.FakeMemberDirectory;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.topic.FakeTopicStore;
import com.edgefromzero.content.topic.domain.TopicName;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReadPublicPostsTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    private static final String REPO = "https://github.com/owner/trading/";

    private FakePostStore store;
    private FakeTopicStore topics;
    private FakeMemberDirectory members;
    private final Map<UUID, PostSeriesNav> navs = new HashMap<>();
    private ReadPublicPosts reads;
    private UUID ada;

    @BeforeEach
    void setUp() {
        store = new FakePostStore();
        topics = new FakeTopicStore();
        members = new FakeMemberDirectory();
        reads = new ReadPublicPosts(store, topics, members, postId -> Optional.ofNullable(navs.get(postId)), REPO);
        ada = UUID.randomUUID();
        members.add(ada, "ada");
    }

    private Post post(String slug, PostStatus status, int minute, PostContent content, String bodyText, UUID author) {
        var published = status == PostStatus.PUBLISHED ? T0.plus(Duration.ofMinutes(minute)) : null;
        var post = new Post(
                UUID.randomUUID(),
                slug,
                content,
                new PostBody("<p>" + bodyText + "</p>", bodyText),
                status,
                author,
                published,
                status == PostStatus.SCHEDULED ? T0.plus(Duration.ofDays(1)) : null,
                published,
                published != null,
                null,
                T0,
                T0,
                1);
        store.put(post);
        var linked = topics.findOrCreate(TopicName.forPost(List.of("Risk", "Python")), "it", T0);
        topics.replaceForPost(
                post.id(), linked.stream().map(topic -> topic.id()).toList(), T0);
        return post;
    }

    private Post published(String slug, int minute) {
        return post(slug, PostStatus.PUBLISHED, minute, article(slug), "Some words here", ada);
    }

    private static PostContent article(String title) {
        return PostContent.of(title, EXCERPT, "article", null, null, null, null, null);
    }

    private static void assertNotFound(String slug, ReadPublicPosts reads) {
        assertThatThrownBy(() -> reads.viewPublicPost(slug))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
    }

    @Test
    void listPublicPosts_mixedStatuses_listsOnlyPublishedNewestFirst() {
        published("older", 1);
        published("newer", 2);
        post("draft", PostStatus.DRAFT, 0, article("draft"), "x", ada);
        post("review", PostStatus.IN_REVIEW, 0, article("review"), "x", ada);
        post("later", PostStatus.SCHEDULED, 0, article("later"), "x", ada);
        post("gone", PostStatus.UNPUBLISHED, 0, article("gone"), "x", ada);

        var page = reads.listPublicPosts(0, 20);

        assertThat(page.items()).extracting(PostSummary::slug).containsExactly("newer", "older");
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items().get(0).topics()).extracting(TopicView::slug).containsExactly("python", "risk");
        assertThat(page.items().get(0).readingMinutes()).isEqualTo(1);
    }

    @Test
    void listPublicPosts_pageOf25_readsPostsCountAndTopicsOnceAndNoAuthors() {
        for (var i = 0; i < 30; i++) {
            published("post-" + i, i);
        }

        var page = reads.listPublicPosts(0, 25);

        assertThat(page.items()).hasSize(25);
        assertThat(page.total()).isEqualTo(30);
        assertThat(store.publishedCalls).isEqualTo(2);
        assertThat(topics.topicsOfCalls).isEqualTo(1);
        assertThat(members.calls).isZero();
    }

    @Test
    void listPublicPosts_pagingOutOfBounds_isValidationFailed() {
        for (var bad : List.of(new int[] {-1, 20}, new int[] {0, 0}, new int[] {0, 101})) {
            assertThatThrownBy(() -> reads.listPublicPosts(bad[0], bad[1]))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        }
        assertThat(reads.listPublicPosts(3, 100).items()).isEmpty();
    }

    @Test
    void viewPublicPost_published_hasBodyAuthorReadingTimeAndRepoUrl() {
        var content = PostContent.of(
                "Ticks",
                EXCERPT,
                "gotcha",
                "KeyError: 'close'",
                "dQw4w9WgXcQ",
                "v1.2/step-3",
                "public/content/2026/a.png",
                "A chart");
        post("ticks", PostStatus.PUBLISHED, 5, content, "word ".repeat(660), ada);

        var view = reads.viewPublicPost("ticks");

        assertThat(view.displayTitle()).isEqualTo("KeyError: 'close'");
        assertThat(view.title()).isEqualTo("Ticks");
        assertThat(view.readingMinutes()).isEqualTo(3);
        assertThat(view.bodyHtml()).startsWith("<p>");
        assertThat(view.coverUrl()).isEqualTo("/media/content/2026/a.png");
        assertThat(view.repoUrl()).isEqualTo("https://github.com/owner/trading/tree/v1.2%2Fstep-3");
        assertThat(view.youtubeId()).isEqualTo("dQw4w9WgXcQ");
        assertThat(view.author()).isEqualTo(new PublicAuthor("ada", "Name ada", null));
        assertThat(view.publishedAt()).isEqualTo(T0.plus(Duration.ofMinutes(5)));
        assertThat(view.updatedAt()).isNull();
        assertThat(members.calls).isEqualTo(1);
    }

    @Test
    void viewPublicPost_noAuthorOrDeletedAuthor_hasNullAuthorAndNoRepoUrl() {
        post("orphan", PostStatus.PUBLISHED, 1, article("orphan"), "x", null);
        post("deleted", PostStatus.PUBLISHED, 2, article("deleted"), "x", UUID.randomUUID());

        assertThat(reads.viewPublicPost("orphan").author()).isNull();
        assertThat(reads.viewPublicPost("orphan").repoUrl()).isNull();
        assertThat(reads.viewPublicPost("deleted").author()).isNull();
        assertThat(reads.viewPublicPost("deleted").coverUrl()).isNull();
    }

    @Test
    void viewPublicPost_lessonOfASeries_hasTheSeriesNavigationElseNone() {
        var lesson = post("lesson", PostStatus.PUBLISHED, 3, article("lesson"), "x", ada);
        post("alone", PostStatus.PUBLISHED, 4, article("alone"), "x", ada);
        var nav = new PostSeriesNav("basics", "Basics", 2, 3, new PostSeriesNav.LessonLink("one", "One"), null);
        navs.put(lesson.id(), nav);

        assertThat(reads.viewPublicPost("lesson").series()).isEqualTo(nav);
        assertThat(reads.viewPublicPost("alone").series()).isNull();
    }

    @Test
    void viewPublicPost_notPublishedOrUnknown_isNotFound() {
        post("draft", PostStatus.DRAFT, 0, article("draft"), "x", ada);
        post("review", PostStatus.IN_REVIEW, 0, article("review"), "x", ada);
        post("later", PostStatus.SCHEDULED, 0, article("later"), "x", ada);
        post("gone", PostStatus.UNPUBLISHED, 0, article("gone"), "x", ada);

        for (var slug : List.of("draft", "review", "later", "gone", "missing")) {
            assertNotFound(slug, reads);
        }
    }
}
