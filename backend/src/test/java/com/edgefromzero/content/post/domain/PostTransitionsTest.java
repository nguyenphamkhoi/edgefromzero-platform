package com.edgefromzero.content.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;

/** CMS-02: every (status, action) pair; exactly the transitions of section 2 are accepted. */
class PostTransitionsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(3600);
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    private static final PostBody BODY = new PostBody("<p>x</p>", "x");

    enum Action {
        SUBMIT((post, now) -> post.submit(now)),
        APPROVE_NOW((post, now) -> post.approveNow(now)),
        SCHEDULE((post, now) -> post.schedule(now.plusSeconds(3600), now)),
        SEND_BACK((post, now) -> post.sendBack(now)),
        PUBLISH_SCHEDULED((post, now) -> post.publishScheduled(now)),
        UNPUBLISH((post, now) -> post.unpublish(now));

        final BiConsumer<Post, Instant> run;

        Action(BiConsumer<Post, Instant> run) {
            this.run = run;
        }
    }

    /** The only allowed transitions: (from, action) to the resulting status. */
    private static final Map<PostStatus, Map<Action, PostStatus>> ALLOWED = new EnumMap<>(PostStatus.class);

    static {
        for (var status : PostStatus.values()) {
            ALLOWED.put(status, new EnumMap<>(Action.class));
        }
        ALLOWED.get(PostStatus.DRAFT).put(Action.SUBMIT, PostStatus.IN_REVIEW);
        ALLOWED.get(PostStatus.UNPUBLISHED).put(Action.SUBMIT, PostStatus.IN_REVIEW);
        ALLOWED.get(PostStatus.IN_REVIEW).put(Action.APPROVE_NOW, PostStatus.PUBLISHED);
        ALLOWED.get(PostStatus.IN_REVIEW).put(Action.SCHEDULE, PostStatus.SCHEDULED);
        ALLOWED.get(PostStatus.IN_REVIEW).put(Action.SEND_BACK, PostStatus.DRAFT);
        ALLOWED.get(PostStatus.SCHEDULED).put(Action.SEND_BACK, PostStatus.DRAFT);
        ALLOWED.get(PostStatus.SCHEDULED).put(Action.PUBLISH_SCHEDULED, PostStatus.PUBLISHED);
        ALLOWED.get(PostStatus.PUBLISHED).put(Action.UNPUBLISH, PostStatus.UNPUBLISHED);
    }

    private static Post in(PostStatus status, PostBody body) {
        var scheduledAt = status == PostStatus.SCHEDULED ? LATER : null;
        var published = status == PostStatus.PUBLISHED || status == PostStatus.UNPUBLISHED;
        return new Post(
                UUID.randomUUID(),
                "slug",
                PostContent.of("Title", EXCERPT, "article", null, null, null, null, null),
                body,
                status,
                UUID.randomUUID(),
                published ? NOW.minusSeconds(60) : null,
                scheduledAt,
                published ? NOW.minusSeconds(60) : null,
                published,
                null,
                NOW,
                NOW,
                3);
    }

    @Test
    void everyStatusAndAction_acceptsExactlyTheTransitionsOfTheSpec() {
        var accepted = 0;
        for (var status : PostStatus.values()) {
            for (var action : Action.values()) {
                var post = in(status, BODY);
                var target = ALLOWED.get(status).get(action);
                if (target == null) {
                    assertThatThrownBy(() -> action.run.accept(post, NOW))
                            .as("%s from %s", action, status)
                            .isInstanceOf(PostTransitionException.class);
                    assertThat(post.status()).isEqualTo(status);
                } else {
                    action.run.accept(post, NOW);
                    assertThat(post.status()).as("%s from %s", action, status).isEqualTo(target);
                    accepted++;
                }
                assertThat(post.version()).isEqualTo(3);
            }
        }
        assertThat(accepted).isEqualTo(8);
    }

    @Test
    void approveNow_firstTime_publishesFreezesTheSlugAndSetsFirstPublication() {
        var post = in(PostStatus.IN_REVIEW, BODY);

        var first = post.approveNow(NOW);

        assertThat(first).isTrue();
        assertThat(post.publishedAt()).isEqualTo(NOW);
        assertThat(post.firstPublishedAt()).isEqualTo(NOW);
        assertThat(post.slugFrozen()).isTrue();
        assertThat(post.scheduledAt()).isNull();
        assertThat(post.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void publishAgain_afterUnpublishAndResubmit_keepsFirstPublishedAtAndIsNotFirst() {
        var post = in(PostStatus.IN_REVIEW, BODY);
        post.approveNow(NOW);
        post.unpublish(NOW.plusSeconds(10));
        post.submit(NOW.plusSeconds(20));

        var first = post.approveNow(NOW.plusSeconds(30));

        assertThat(first).isFalse();
        assertThat(post.firstPublishedAt()).isEqualTo(NOW);
        assertThat(post.publishedAt()).isEqualTo(NOW.plusSeconds(30));
    }

    @Test
    void schedule_setsTheTimeAndPublishScheduledClearsIt() {
        var post = in(PostStatus.IN_REVIEW, BODY);

        post.schedule(LATER, NOW);

        assertThat(post.status()).isEqualTo(PostStatus.SCHEDULED);
        assertThat(post.scheduledAt()).isEqualTo(LATER);
        assertThat(post.publishedAt()).isNull();
        assertThat(post.slugFrozen()).isFalse();

        assertThat(post.publishScheduled(LATER)).isTrue();
        assertThat(post.scheduledAt()).isNull();
        assertThat(post.publishedAt()).isEqualTo(LATER);
    }

    @Test
    void schedule_notInTheFuture_isRejected() {
        for (var at : Set.of(NOW, NOW.minusSeconds(1))) {
            var post = in(PostStatus.IN_REVIEW, BODY);
            assertThatThrownBy(() -> post.schedule(at, NOW)).isInstanceOf(PostRejectedException.class);
            assertThat(post.status()).isEqualTo(PostStatus.IN_REVIEW);
        }
    }

    @Test
    void sendBack_fromScheduled_clearsTheTime() {
        var post = in(PostStatus.SCHEDULED, BODY);

        post.sendBack(NOW);

        assertThat(post.status()).isEqualTo(PostStatus.DRAFT);
        assertThat(post.scheduledAt()).isNull();
    }

    @Test
    void submit_withoutBodyText_isRejected() {
        var post = in(PostStatus.DRAFT, new PostBody("<p></p>", " "));

        assertThatThrownBy(() -> post.submit(NOW)).isInstanceOf(PostRejectedException.class);
        assertThat(post.status()).isEqualTo(PostStatus.DRAFT);
    }

    @Test
    void edit_inReviewOrScheduled_isNotEditable() {
        for (var status : Set.of(PostStatus.IN_REVIEW, PostStatus.SCHEDULED)) {
            var post = in(status, BODY);
            assertThatThrownBy(() -> post.edit(post.content(), BODY, null, NOW))
                    .isInstanceOf(PostNotEditableException.class);
        }
    }

    @Test
    void edit_published_setsUpdatedContentAt_otherStatusesDoNot() {
        var published = in(PostStatus.PUBLISHED, BODY);
        var draft = in(PostStatus.DRAFT, BODY);

        published.edit(published.content(), BODY, null, LATER);
        draft.edit(draft.content(), BODY, null, LATER);

        assertThat(published.updatedContentAt()).isEqualTo(LATER);
        assertThat(draft.updatedContentAt()).isNull();
    }

    @Test
    void transitionException_namesStatusAndAction() {
        var post = in(PostStatus.DRAFT, BODY);

        assertThatThrownBy(() -> post.unpublish(NOW)).isInstanceOfSatisfying(PostTransitionException.class, e -> {
            assertThat(e.from()).isEqualTo(PostStatus.DRAFT);
            assertThat(e.action()).isEqualTo("unpublished");
        });
    }
}
