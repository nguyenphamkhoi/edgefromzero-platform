package com.edgefromzero.content.redirect.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.content.post.FakeMemberDirectory;
import com.edgefromzero.content.redirect.FakeRedirectStore;
import com.edgefromzero.content.redirect.domain.RedirectPath;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ManageRedirectsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private FakeRedirectStore store;
    private AuditRecorder audit;
    private ManageRedirects redirects;
    private RedirectActor admin;

    @BeforeEach
    void setUp() {
        store = new FakeRedirectStore();
        audit = mock(AuditRecorder.class);
        var members = new FakeMemberDirectory();
        admin = new RedirectActor(UUID.randomUUID(), "203.0.113.7");
        members.add(admin.id(), "root");
        redirects = new ManageRedirects(store, new RedirectAudit(audit, members), Clock.fixed(NOW, ZoneOffset.UTC));
        store.postSlugs.add("live");
        store.postSlugs.add("other");
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(code);
    }

    private AuditEntry lastAudit() {
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, atLeastOnce()).record(eq("content"), entry.capture());
        return entry.getValue();
    }

    // --- create

    @Test
    void createRedirect_toAPost_isStoredAndAudited() {
        var view = redirects.createRedirect(admin, "/posts/old", "/posts/live/");

        assertThat(view.fromPath()).isEqualTo("/posts/old/");
        assertThat(view.toPath()).isEqualTo("/posts/live/");
        assertThat(view.statusCode()).isEqualTo(301);
        assertThat(view.hits()).isZero();
        assertThat(view.lastHitAt()).isNull();
        assertThat(view.createdAt()).isEqualTo(NOW);
        var entry = lastAudit();
        assertThat(entry.action()).isEqualTo("redirect.created");
        assertThat(entry.targetType()).isEqualTo("redirect");
        assertThat(entry.targetId()).isEqualTo(view.id().toString());
        assertThat(entry.actorLabel()).isEqualTo("root");
        assertThat(entry.ip()).isEqualTo("203.0.113.7");
        assertThat(entry.before()).isNull();
        assertThat(entry.after()).containsEntry("fromPath", "/posts/old/").containsEntry("toPath", "/posts/live/");
    }

    @Test
    void createRedirect_targetIsASource_isStoredPointingToTheFinalTarget() {
        store.put("/posts/middle/", "/posts/live/");

        var view = redirects.createRedirect(admin, "/posts/old/", "/posts/middle/");

        assertThat(view.toPath()).isEqualTo("/posts/live/");
    }

    @Test
    void createRedirect_redirectsPointingToTheSource_areCollapsed() {
        var stale = store.put("/posts/older/", "/posts/old/");

        redirects.createRedirect(admin, "/posts/old/", "/posts/live/");

        assertThat(store.findById(stale.id()).orElseThrow().to().value()).isEqualTo("/posts/live/");
    }

    @Test
    void createRedirect_sameFromAndTo_isALoop() {
        assertCode(
                () -> redirects.createRedirect(admin, "/posts/live/", "/posts/live"), RedirectErrorCode.REDIRECT_LOOP);
    }

    @Test
    void createRedirect_chainBackToTheSource_isALoop() {
        store.put("/posts/middle/", "/posts/old/");

        assertCode(
                () -> redirects.createRedirect(admin, "/posts/old/", "/posts/middle/"),
                RedirectErrorCode.REDIRECT_LOOP);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void createRedirect_sourceAlreadyRedirects_isRedirectExists() {
        store.put("/posts/old/", "/posts/other/");

        assertCode(
                () -> redirects.createRedirect(admin, "/posts/old/", "/posts/live/"),
                RedirectErrorCode.REDIRECT_EXISTS);
    }

    @Test
    void createRedirect_sourceHeldByAPost_isFromInUse() {
        assertCode(
                () -> redirects.createRedirect(admin, "/posts/other/", "/posts/live/"),
                RedirectErrorCode.REDIRECT_FROM_IN_USE);
    }

    @Test
    void createRedirect_targetIsNoPost_isValidationFailed() {
        assertCode(
                () -> redirects.createRedirect(admin, "/posts/old/", "/posts/nowhere/"),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void createRedirect_absoluteUrlOrOtherPath_isValidationFailed() {
        assertCode(
                () -> redirects.createRedirect(admin, "/posts/old/", "https://evil.example/"),
                CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> redirects.createRedirect(admin, "/forum/old/", "/posts/live/"),
                CommonErrorCode.VALIDATION_FAILED);
    }

    // --- update

    @Test
    void updateRedirect_newTarget_isRetargetedAndAuditedWithBeforeAndAfter() {
        var redirect = store.put("/posts/old/", "/posts/live/");

        var view = redirects.updateRedirect(admin, redirect.id(), "/posts/other");

        assertThat(view.toPath()).isEqualTo("/posts/other/");
        assertThat(store.findById(redirect.id()).orElseThrow().to().value()).isEqualTo("/posts/other/");
        var entry = lastAudit();
        assertThat(entry.action()).isEqualTo("redirect.updated");
        assertThat(entry.before()).containsEntry("toPath", "/posts/live/");
        assertThat(entry.after()).containsEntry("toPath", "/posts/other/");
    }

    @Test
    void updateRedirect_sameTarget_recordsNothing() {
        var redirect = store.put("/posts/old/", "/posts/live/");

        var view = redirects.updateRedirect(admin, redirect.id(), "/posts/live/");

        assertThat(view.toPath()).isEqualTo("/posts/live/");
        verify(audit, never()).record(any(), any());
    }

    @Test
    void updateRedirect_toItsOwnSourceOrBackThroughAChain_isALoop() {
        var redirect = store.put("/posts/old/", "/posts/live/");
        store.put("/posts/middle/", "/posts/old/");

        assertCode(
                () -> redirects.updateRedirect(admin, redirect.id(), "/posts/old/"), RedirectErrorCode.REDIRECT_LOOP);
        assertCode(
                () -> redirects.updateRedirect(admin, redirect.id(), "/posts/middle/"),
                RedirectErrorCode.REDIRECT_LOOP);
    }

    @Test
    void updateRedirect_unknownOrBadPathOrNoPost_isRefused() {
        var redirect = store.put("/posts/old/", "/posts/live/");

        assertCode(() -> redirects.updateRedirect(admin, UUID.randomUUID(), "/posts/live/"), CommonErrorCode.NOT_FOUND);
        assertCode(() -> redirects.updateRedirect(admin, redirect.id(), "/x/"), CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> redirects.updateRedirect(admin, redirect.id(), "/posts/none/"),
                CommonErrorCode.VALIDATION_FAILED);
    }

    // --- delete

    @Test
    void deleteRedirect_existing_isGoneAndAuditedWithItsPaths() {
        var redirect = store.put("/posts/old/", "/posts/live/");

        redirects.deleteRedirect(admin, redirect.id());

        assertThat(store.findById(redirect.id())).isEmpty();
        var entry = lastAudit();
        assertThat(entry.action()).isEqualTo("redirect.deleted");
        assertThat(entry.before()).containsEntry("fromPath", "/posts/old/").containsEntry("toPath", "/posts/live/");
        assertThat(entry.after()).isNull();
    }

    @Test
    void deleteRedirect_unknown_isNotFound() {
        assertCode(() -> redirects.deleteRedirect(admin, UUID.randomUUID()), CommonErrorCode.NOT_FOUND);
    }

    // --- search

    @Test
    void searchRedirects_query_matchesEitherPath() {
        store.put("/posts/alpha/", "/posts/live/");
        store.put("/posts/beta/", "/posts/other/");

        assertThat(redirects.searchRedirects("ALPHA", 0, 25).items())
                .extracting(RedirectView::fromPath)
                .containsExactly("/posts/alpha/");
        assertThat(redirects.searchRedirects("other", 0, 25).total()).isEqualTo(1);
        var all = redirects.searchRedirects("  ", 0, 1);
        assertThat(all.total()).isEqualTo(2);
        assertThat(all.items()).hasSize(1);
        assertThat(all.size()).isEqualTo(1);
    }

    @Test
    void searchRedirects_outOfRange_isValidationFailed() {
        assertCode(() -> redirects.searchRedirects(null, -1, 25), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> redirects.searchRedirects(null, 0, 0), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> redirects.searchRedirects(null, 0, 101), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> redirects.searchRedirects("x".repeat(101), 0, 25), CommonErrorCode.VALIDATION_FAILED);
    }

    // --- the public 301

    @Test
    void followPostRedirect_publishedTarget_answersTheSlugAndCountsTheHit() {
        store.put("/posts/old/", "/posts/live/");
        store.put("/posts/hidden/", "/posts/other/");
        store.publishedSlugs.add("live");
        var follow = new FollowRedirects(store, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(follow.followPostRedirect("old")).contains("live");
        assertThat(follow.followPostRedirect("hidden")).isEmpty();
        assertThat(follow.followPostRedirect("Not a slug")).isEmpty();
        assertThat(follow.followPostRedirect("unknown")).isEmpty();
        assertThat(store.hits).containsOnlyKeys("/posts/old/");
        verify(audit, times(0)).record(any(), any());
        assertThat(RedirectPath.ofSlug("live").slug()).isEqualTo("live");
    }
}
