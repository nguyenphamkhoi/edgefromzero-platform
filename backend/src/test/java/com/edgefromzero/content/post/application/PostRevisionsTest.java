package com.edgefromzero.content.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.FakeMemberDirectory;
import com.edgefromzero.content.post.FakePostRevisionStore;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.content.post.domain.RevisionReason;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PostRevisionsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private FakePostStore posts;
    private FakePostRevisionStore store;
    private FakeMemberDirectory members;
    private PostRevisions revisions;
    private Editor ada;
    private Editor bob;
    private Editor admin;
    private UUID postId;

    @BeforeEach
    void setUp() {
        posts = new FakePostStore();
        store = new FakePostRevisionStore(posts);
        members = new FakeMemberDirectory();
        revisions = new PostRevisions(store, posts, members);
        ada = new Editor(UUID.randomUUID(), false);
        bob = new Editor(UUID.randomUUID(), false);
        admin = new Editor(UUID.randomUUID(), true);
        members.add(ada.id(), "ada");
        members.add(admin.id(), "admin");
        var content = PostContent.of("Title", EXCERPT, "article", null, null, null, null, null);
        var post = Post.draft(UUID.randomUUID(), ada.id(), "title", content, new PostBody("<p>b</p>", "b"), NOW);
        posts.put(post);
        postId = post.id();
    }

    private void revision(int number, RevisionReason reason, String createdBy, String comment) {
        store.add(new PostRevision(
                postId, number, reason, "Title " + number, EXCERPT, "<p>" + number + "</p>", comment, NOW, createdBy));
    }

    private static void assertCode(ThrowingCallable call, CommonErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void listPostRevisions_ownPost_isNewestFirstPagedWithWhoInOneDirectoryCall() {
        revision(1, RevisionReason.SUBMIT, ada.id().toString(), "Fix it");
        revision(2, RevisionReason.EDIT_PUBLISHED, admin.id().toString(), null);
        revision(3, RevisionReason.IMPORT, "system", null);
        members.calls = 0;

        var first = revisions.listPostRevisions(ada, postId, 0, 2);
        var second = revisions.listPostRevisions(ada, postId, 1, 2);

        assertThat(first.total()).isEqualTo(3);
        assertThat(first.items()).extracting(RevisionListItem::number).containsExactly(3, 2);
        assertThat(first.items().get(0).createdBy()).isNull();
        assertThat(first.items().get(1).createdBy().handle()).isEqualTo("admin");
        assertThat(second.items()).singleElement().satisfies(item -> {
            assertThat(item.number()).isEqualTo(1);
            assertThat(item.hasReviewComment()).isTrue();
            assertThat(item.createdBy().id()).isEqualTo(ada.id());
        });
        assertThat(members.calls).isEqualTo(2);
    }

    @Test
    void listPostRevisions_noRevisionWithAnAccount_asksTheDirectoryNothing() {
        members.calls = 0;

        var page = revisions.listPostRevisions(admin, postId, 0, 25);

        assertThat(page.items()).isEmpty();
        assertThat(members.calls).isZero();
    }

    @Test
    void listPostRevisions_refusals() {
        assertCode(() -> revisions.listPostRevisions(bob, postId, 0, 25), CommonErrorCode.NOT_FOUND);
        assertCode(() -> revisions.listPostRevisions(ada, UUID.randomUUID(), 0, 25), CommonErrorCode.NOT_FOUND);
        assertCode(() -> revisions.listPostRevisions(ada, postId, -1, 25), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> revisions.listPostRevisions(ada, postId, 0, 0), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> revisions.listPostRevisions(ada, postId, 0, 101), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void viewPostRevision_known_hasBodyCommentAndWho_elseNotFound() {
        revision(1, RevisionReason.SUBMIT, ada.id().toString(), "Fix it");
        revision(2, RevisionReason.IMPORT, "system", null);
        members.add(UUID.randomUUID(), "unused");

        var view = revisions.viewPostRevision(admin, postId, 1);

        assertThat(view.bodyHtml()).isEqualTo("<p>1</p>");
        assertThat(view.reviewComment()).isEqualTo("Fix it");
        assertThat(view.createdBy().handle()).isEqualTo("ada");
        assertThat(revisions.viewPostRevision(ada, postId, 2).createdBy()).isNull();
        assertCode(() -> revisions.viewPostRevision(ada, postId, 3), CommonErrorCode.NOT_FOUND);
        assertCode(() -> revisions.viewPostRevision(bob, postId, 1), CommonErrorCode.NOT_FOUND);
    }

    @Test
    void internalReads_delegateToTheStore() {
        assertThat(revisions.latestNumber(postId)).isZero();
        revision(1, RevisionReason.PREVIEW, ada.id().toString(), null);

        assertThat(revisions.latestNumber(postId)).isEqualTo(1);
        assertThat(revisions.find(postId, 1))
                .get()
                .extracting(PostRevision::reason)
                .isEqualTo(RevisionReason.PREVIEW);
        assertThat(revisions.find(postId, 2)).isEmpty();
        assertThat(revisions.lastPublished(postId)).isEmpty();
    }
}
