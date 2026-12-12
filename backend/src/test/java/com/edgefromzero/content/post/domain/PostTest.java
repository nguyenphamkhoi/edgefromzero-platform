package com.edgefromzero.content.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PostTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    private static final PostBody BODY = new PostBody("<p>x</p>", "x");

    private static PostContent content(String title) {
        return PostContent.of(title, EXCERPT, "article", null, null, null, null, null);
    }

    @Test
    void draft_isADraftOfItsAuthorAtVersion0() {
        var author = UUID.randomUUID();

        var post = Post.draft(UUID.randomUUID(), author, "title", content("Title"), BODY, NOW);

        assertThat(post.status()).isEqualTo(PostStatus.DRAFT);
        assertThat(post.authorId()).isEqualTo(author);
        assertThat(post.version()).isZero();
        assertThat(post.slugFrozen()).isFalse();
        assertThat(post.createdAt()).isEqualTo(NOW);
        assertThat(post.updatedAt()).isEqualTo(NOW);
        assertThat(post.publishedAt()).isNull();
    }

    @Test
    void reachableBy_ownerOrPublisherOnly() {
        var author = UUID.randomUUID();
        var post = Post.draft(UUID.randomUUID(), author, "title", content("Title"), BODY, NOW);

        assertThat(post.reachableBy(author, false)).isTrue();
        assertThat(post.reachableBy(UUID.randomUUID(), false)).isFalse();
        assertThat(post.reachableBy(UUID.randomUUID(), true)).isTrue();
    }

    @Test
    void reachableBy_postWithoutAuthor_onlyPublisher() {
        var post = new Post(
                UUID.randomUUID(),
                "s",
                content("T"),
                BODY,
                PostStatus.DRAFT,
                null,
                null,
                null,
                null,
                false,
                null,
                NOW,
                NOW,
                3);

        assertThat(post.reachableBy(UUID.randomUUID(), false)).isFalse();
        assertThat(post.reachableBy(UUID.randomUUID(), true)).isTrue();
    }

    @Test
    void edit_replacesContentAndSlug_stored_raisesTheVersion() {
        var post = Post.draft(UUID.randomUUID(), UUID.randomUUID(), "old", content("Old"), BODY, NOW);
        var later = NOW.plusSeconds(60);

        assertThat(post.slugFollows("New")).isTrue();
        assertThat(post.slugFollows("Old")).isFalse();
        post.edit(content("New"), new PostBody("<p>y</p>", "y"), "new", later);
        post.stored();

        assertThat(post.slug()).isEqualTo("new");
        assertThat(post.content().title()).isEqualTo("New");
        assertThat(post.body().text()).isEqualTo("y");
        assertThat(post.updatedAt()).isEqualTo(later);
        assertThat(post.version()).isEqualTo(1);
    }

    @Test
    void edit_frozenSlug_keepsItAndRefusesAnother() {
        var post = new Post(
                UUID.randomUUID(),
                "frozen",
                content("T"),
                BODY,
                PostStatus.PUBLISHED,
                UUID.randomUUID(),
                NOW,
                null,
                NOW,
                true,
                null,
                NOW,
                NOW,
                0);

        assertThat(post.slugFollows("Other")).isFalse();
        post.edit(content("Other"), BODY, null, NOW);
        assertThat(post.slug()).isEqualTo("frozen");
        assertThatThrownBy(() -> post.edit(content("Other"), BODY, "other", NOW))
                .isInstanceOf(IllegalStateException.class);
    }
}
