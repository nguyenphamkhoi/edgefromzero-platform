package com.edgefromzero.content.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** CMS-06: the Slug changes only once frozen; before, it follows the title (CMS-01), after, never through an edit. */
class PostSlugChangeTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    private static final PostBody BODY = new PostBody("<p>x</p>", "x");

    private static PostContent content(String title) {
        return PostContent.of(title, EXCERPT, "article", null, null, null, null, null);
    }

    private static Post draft() {
        return Post.draft(UUID.randomUUID(), UUID.randomUUID(), "first-title", content("First title"), BODY, NOW);
    }

    @Test
    void changeSlug_frozen_changesTheSlugOnly() {
        var post = draft();
        post.submit(NOW);
        post.approveNow(NOW);
        var later = NOW.plusSeconds(60);

        post.changeSlug("new-name", later);

        assertThat(post.slug()).isEqualTo("new-name");
        assertThat(post.updatedAt()).isEqualTo(later);
        assertThat(post.content().title()).isEqualTo("First title");
        assertThat(post.updatedContentAt()).isNull();
    }

    @Test
    void changeSlug_notFrozen_isRefused() {
        var post = draft();

        assertThatThrownBy(() -> post.changeSlug("new-name", NOW)).isInstanceOf(IllegalStateException.class);
        assertThat(post.slug()).isEqualTo("first-title");
    }

    @Test
    void slugFollows_afterFirstPublicationUnpublishAndSecondPublication_neverAgain() {
        var post = draft();
        assertThat(post.slugFollows("Second title")).isTrue();

        post.submit(NOW);
        post.approveNow(NOW);
        assertThat(post.slugFrozen()).isTrue();
        assertThat(post.slugFollows("Second title")).isFalse();
        post.unpublish(NOW);
        assertThat(post.slugFollows("Second title")).isFalse();
        post.edit(content("Second title"), BODY, null, NOW);
        post.submit(NOW);
        post.approveNow(NOW);

        assertThat(post.slugFollows("Third title")).isFalse();
        assertThat(post.slug()).isEqualTo("first-title");
        assertThatThrownBy(() -> post.edit(content("Third title"), BODY, "third-title", NOW))
                .isInstanceOf(IllegalStateException.class);
    }
}
