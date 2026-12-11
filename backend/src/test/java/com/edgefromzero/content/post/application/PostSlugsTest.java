package com.edgefromzero.content.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.content.post.FakeMemberDirectory;
import com.edgefromzero.content.post.FakePostRevisionStore;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.redirect.FakeRedirectStore;
import com.edgefromzero.content.redirect.application.RedirectActor;
import com.edgefromzero.content.redirect.application.RedirectAudit;
import com.edgefromzero.content.redirect.application.RedirectErrorCode;
import com.edgefromzero.content.topic.FakeTopicStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PostSlugsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private FakePostStore posts;
    private FakeRedirectStore redirects;
    private AuditRecorder audit;
    private OutboxPublisher outbox;
    private PostSlugs slugs;
    private RedirectActor admin;

    @BeforeEach
    void setUp() {
        posts = new FakePostStore();
        redirects = new FakeRedirectStore();
        redirects.holds = slug -> posts.slugTaken(slug, null);
        audit = mock(AuditRecorder.class);
        outbox = mock(OutboxPublisher.class);
        var members = new FakeMemberDirectory();
        admin = new RedirectActor(UUID.randomUUID(), null);
        members.add(admin.id(), "root");
        slugs = new PostSlugs(
                posts,
                redirects,
                new RedirectAudit(audit, members),
                new FakeTopicStore(),
                members,
                new FakePostRevisionStore(posts),
                outbox,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Post post(String slug, boolean publish) {
        var post = Post.draft(
                UUID.randomUUID(),
                UUID.randomUUID(),
                slug,
                PostContent.of("Title " + slug, EXCERPT, "article", null, null, null, null, null),
                new PostBody("<p>x</p>", "x"),
                NOW);
        if (publish) {
            post.submit(NOW);
            post.approveNow(NOW);
        }
        posts.put(post);
        return post;
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(code);
    }

    @Test
    void changePostSlug_frozen_changesTheSlugWithARedirectEventAndAudit() {
        var post = post("old-name", true);

        var view = slugs.changePostSlug(admin, post.id(), "new-name", 0);

        assertThat(view.slug()).isEqualTo("new-name");
        assertThat(view.version()).isEqualTo(1);
        assertThat(posts.get(post.id()).slug()).isEqualTo("new-name");
        assertThat(redirects.all()).singleElement().satisfies(r -> {
            assertThat(r.from().value()).isEqualTo("/posts/old-name/");
            assertThat(r.to().value()).isEqualTo("/posts/new-name/");
        });
        verify(outbox)
                .publish(
                        "content",
                        "content.post.slug-changed",
                        1,
                        new PostEvents.PostSlugChanged(post.id(), "old-name", "new-name"));
        var entries = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, times(2)).record(eq("content"), entries.capture());
        var changed = entries.getAllValues().get(0);
        assertThat(changed.action()).isEqualTo("post.slug-changed");
        assertThat(changed.targetType()).isEqualTo("post");
        assertThat(changed.before()).containsEntry("slug", "old-name");
        assertThat(changed.after()).containsEntry("slug", "new-name").containsEntry("redirectsRewritten", 0);
        assertThat(entries.getAllValues().get(1).action()).isEqualTo("redirect.created");
    }

    @Test
    void changePostSlug_threeRenames_collapseToOneHopEach() {
        var post = post("one", true);

        slugs.changePostSlug(admin, post.id(), "two", 0);
        slugs.changePostSlug(admin, post.id(), "three", 1);
        slugs.changePostSlug(admin, post.id(), "four", 2);

        assertThat(redirects.all())
                .extracting(r -> r.from().slug() + ">" + r.to().slug())
                .containsExactlyInAnyOrder("one>four", "two>four", "three>four");
    }

    @Test
    void changePostSlug_backToAnOldSlug_isALoop() {
        var post = post("first", true);
        slugs.changePostSlug(admin, post.id(), "second", 0);

        assertCode(() -> slugs.changePostSlug(admin, post.id(), "first", 1), RedirectErrorCode.REDIRECT_LOOP);
        assertCode(() -> slugs.changePostSlug(admin, post.id(), "second", 1), RedirectErrorCode.REDIRECT_LOOP);
        assertThat(posts.get(post.id()).slug()).isEqualTo("second");
    }

    @Test
    void changePostSlug_toTheOldSlugOfAnotherPost_isRedirectExists() {
        var other = post("taken-before", true);
        slugs.changePostSlug(admin, other.id(), "elsewhere", 0);
        var post = post("mine", true);

        assertCode(() -> slugs.changePostSlug(admin, post.id(), "taken-before", 0), RedirectErrorCode.REDIRECT_EXISTS);
    }

    @Test
    void changePostSlug_slugOfAnotherPost_isSlugTaken() {
        post("held", false);
        var post = post("mine", true);

        assertCode(() -> slugs.changePostSlug(admin, post.id(), "held", 0), PostErrorCode.SLUG_TAKEN);
    }

    @Test
    void changePostSlug_lostSlugRace_isSlugTaken() {
        var post = post("mine", true);
        posts.raceSlug = "racy";

        assertCode(() -> slugs.changePostSlug(admin, post.id(), "racy", 0), PostErrorCode.SLUG_TAKEN);
    }

    @Test
    void changePostSlug_notFrozen_isSlugNotFrozen() {
        var post = post("draft-only", false);

        assertCode(() -> slugs.changePostSlug(admin, post.id(), "new-name", 0), RedirectErrorCode.SLUG_NOT_FROZEN);
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void changePostSlug_staleVersionUnknownPostOrBadSlug_isRefused() {
        var post = post("mine", true);

        assertCode(() -> slugs.changePostSlug(admin, post.id(), "new-name", 7), PostErrorCode.POST_VERSION_CONFLICT);
        assertCode(() -> slugs.changePostSlug(admin, UUID.randomUUID(), "new-name", 0), CommonErrorCode.NOT_FOUND);
        for (var bad : new String[] {null, "", "Bad", "a--b", "-a", "a".repeat(81)}) {
            assertCode(() -> slugs.changePostSlug(admin, post.id(), bad, 0), CommonErrorCode.VALIDATION_FAILED);
        }
    }
}
