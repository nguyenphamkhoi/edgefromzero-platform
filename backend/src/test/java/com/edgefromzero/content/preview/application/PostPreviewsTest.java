package com.edgefromzero.content.preview.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.content.post.FakeMemberDirectory;
import com.edgefromzero.content.post.FakePostRevisionStore;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.post.application.ReadPublicPosts;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.RevisionReason;
import com.edgefromzero.content.preview.domain.PreviewToken;
import com.edgefromzero.content.topic.FakeTopicStore;
import com.edgefromzero.content.topic.domain.TopicName;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** CMS-15 without Spring: pinning, replacing, the answer's fields and the one {@code 404}. */
class PostPreviewsTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private FakePostStore posts;
    private FakePostRevisionStore revisionStore;
    private FakeMemberDirectory members;
    private FakeTopicStore topics;
    private MapTokenStore tokens;
    private AuditRecorder audit;
    private UUID ada;
    private UUID bob;
    private Post post;

    /** {@code content.preview_tokens} in memory, with the JDBC adapter's replace and expiry rules. */
    static final class MapTokenStore implements PreviewTokenStore {
        final Map<String, Pin> rows = new HashMap<>();
        FakePostStore posts;

        @Override
        public boolean lockPost(UUID postId) {
            return posts.findById(postId).isPresent();
        }

        @Override
        public void replace(UUID postId, String tokenHash, int revisionNumber, Instant expiresAt, Instant createdAt) {
            rows.values().removeIf(pin -> pin.postId().equals(postId));
            rows.put(tokenHash, new Pin(postId, revisionNumber, expiresAt));
        }

        @Override
        public Optional<Pin> findValid(String tokenHash, Instant now) {
            return Optional.ofNullable(rows.get(tokenHash))
                    .filter(pin -> pin.expiresAt().isAfter(now));
        }
    }

    @BeforeEach
    void setUp() {
        posts = new FakePostStore();
        revisionStore = new FakePostRevisionStore(posts);
        members = new FakeMemberDirectory();
        topics = new FakeTopicStore();
        tokens = new MapTokenStore();
        tokens.posts = posts;
        audit = mock(AuditRecorder.class);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
        members.add(ada, "ada");
        var content = PostContent.of("Draft title", EXCERPT, "gotcha", "ValueError: x", null, "v1.0", null, null);
        post = Post.draft(UUID.randomUUID(), ada, "draft-title", content, new PostBody("<p>Body</p>", "Body"), NOW);
        posts.put(post);
        var found = topics.findOrCreate(TopicName.forPost(List.of("Risk")), "it", NOW);
        topics.replaceForPost(post.id(), List.of(found.get(0).id()), NOW);
    }

    private SharePostPreview share(Instant at) {
        return new SharePostPreview(
                tokens,
                posts,
                new PostRevisions(revisionStore, posts, members),
                revisionStore,
                members,
                audit,
                Clock.fixed(at, ZoneOffset.UTC),
                "https://beta.example.com/");
    }

    private ReadPostPreview read(Instant at) {
        return new ReadPostPreview(
                tokens,
                new PostRevisions(revisionStore, posts, members),
                posts,
                topics,
                members,
                new ReadPublicPosts(posts, topics, members, id -> Optional.empty(), "https://github.com/o/t"),
                Clock.fixed(at, ZoneOffset.UTC));
    }

    private static String token(PreviewLink link) {
        return link.url().substring(link.url().indexOf("#token=") + "#token=".length());
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void sharePostPreview_neverSubmittedDraft_writesAPreviewRevisionAndAudits() {
        var link = share(NOW).sharePostPreview(new PreviewActor(ada, false, "203.0.113.9"), post.id());

        assertThat(link.url()).startsWith("https://beta.example.com/preview#token=");
        assertThat(token(link)).hasSize(PreviewToken.RAW_LENGTH).matches("[A-Za-z0-9_-]+");
        assertThat(link.revisionNumber()).isEqualTo(1);
        assertThat(link.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(link.toString()).doesNotContain(token(link));
        assertThat(revisionStore.all()).singleElement().satisfies(revision -> {
            assertThat(revision.reason()).isEqualTo(RevisionReason.PREVIEW);
            assertThat(revision.createdBy()).isEqualTo(ada.toString());
        });
        assertThat(tokens.rows).containsOnlyKeys(PreviewToken.hash(token(link)));
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("content"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("post.preview-shared");
        assertThat(entry.getValue().actorLabel()).isEqualTo("ada");
        assertThat(entry.getValue().ip()).isEqualTo("203.0.113.9");
        assertThat(entry.getValue().after())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "revisionNumber",
                        1,
                        "expiresAt",
                        NOW.plus(Duration.ofDays(7)).toString()));
    }

    @Test
    void sharePostPreview_newestRevisionHoldsTheSameContent_reusesItAndReplacesTheEarlierToken() {
        var first = share(NOW).sharePostPreview(new PreviewActor(ada, false, null), post.id());
        var second = share(NOW.plusSeconds(60)).sharePostPreview(new PreviewActor(ada, false, null), post.id());

        assertThat(second.revisionNumber()).isEqualTo(first.revisionNumber());
        assertThat(revisionStore.all()).hasSize(1);
        assertThat(tokens.rows).containsOnlyKeys(PreviewToken.hash(token(second)));
        assertCode(() -> read(NOW.plusSeconds(61)).readPostPreview(token(first)), PreviewErrorCode.PREVIEW_NOT_FOUND);
    }

    @Test
    void sharePostPreview_contentChangedSinceTheNewestRevision_writesANewOne() {
        share(NOW).sharePostPreview(new PreviewActor(ada, false, null), post.id());
        var content = PostContent.of("Draft title two", EXCERPT, "article", null, null, null, null, null);
        post.edit(content, new PostBody("<p>Body two</p>", "Body two"), null, NOW.plusSeconds(5));
        posts.put(post);

        var link = share(NOW.plusSeconds(10)).sharePostPreview(new PreviewActor(ada, false, null), post.id());

        assertThat(link.revisionNumber()).isEqualTo(2);
        assertThat(revisionStore.all().get(1).title()).isEqualTo("Draft title two");
    }

    @Test
    void sharePostPreview_anotherAuthorsOrUnknownPost_is404WithoutAuditButAnyPostForPublishers() {
        assertCode(
                () -> share(NOW).sharePostPreview(new PreviewActor(bob, false, null), post.id()),
                CommonErrorCode.NOT_FOUND);
        assertCode(
                () -> share(NOW).sharePostPreview(new PreviewActor(ada, false, null), UUID.randomUUID()),
                CommonErrorCode.NOT_FOUND);
        verify(audit, never()).record(any(), any());

        var link = share(NOW).sharePostPreview(new PreviewActor(bob, true, null), post.id());

        assertThat(entryLabel()).isEqualTo(bob.toString());
        assertThat(link.revisionNumber()).isEqualTo(1);
    }

    private String entryLabel() {
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("content"), entry.capture());
        return entry.getValue().actorLabel();
    }

    @Test
    void readPostPreview_validToken_showsThePinnedRevisionWithThePostsCurrentFields() {
        var link = share(NOW).sharePostPreview(new PreviewActor(ada, false, null), post.id());
        var content = PostContent.of("Later title", EXCERPT, "gotcha", "KeyError: y", null, "v2.0", null, null);
        post.edit(content, new PostBody("<p>Later body</p>", "Later body"), null, NOW.plusSeconds(5));
        posts.put(post);

        var preview = read(NOW.plusSeconds(10)).readPostPreview(token(link));

        assertThat(preview.title()).isEqualTo("Draft title");
        assertThat(preview.bodyHtml()).isEqualTo("<p>Body</p>");
        assertThat(preview.excerpt()).isEqualTo(EXCERPT);
        assertThat(preview.kind()).isEqualTo("gotcha");
        assertThat(preview.errorText()).isEqualTo("KeyError: y");
        assertThat(preview.displayTitle()).isEqualTo("KeyError: y");
        assertThat(preview.repoRef()).isEqualTo("v2.0");
        assertThat(preview.repoUrl()).isEqualTo("https://github.com/o/t/tree/v2.0");
        assertThat(preview.topics()).extracting(topic -> topic.name()).containsExactly("Risk");
        assertThat(preview.author().handle()).isEqualTo("ada");
        assertThat(preview.revisionNumber()).isEqualTo(1);
        assertThat(preview.revisionCreatedAt()).isEqualTo(NOW);
        assertThat(preview.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(preview.coverUrl()).isNull();
    }

    @Test
    void readPostPreview_articleWithoutAuthorInTheDirectory_usesTheTitleAndNoAuthor() {
        var content = PostContent.of("Plain title", EXCERPT, "article", null, null, null, null, null);
        var orphan = Post.draft(UUID.randomUUID(), bob, "plain-title", content, new PostBody("<p>B</p>", "B"), NOW);
        posts.put(orphan);
        var link = share(NOW).sharePostPreview(new PreviewActor(ada, true, null), orphan.id());

        var preview = read(NOW).readPostPreview(token(link));

        assertThat(preview.displayTitle()).isEqualTo("Plain title");
        assertThat(preview.author()).isNull();
        assertThat(preview.topics()).isEmpty();
        assertThat(preview.repoUrl()).isNull();
    }

    @Test
    void readPostPreview_expiredUnknownOrMalformed_isTheOneAnswer() {
        var link = share(NOW).sharePostPreview(new PreviewActor(ada, false, null), post.id());

        assertThat(read(NOW.plus(Duration.ofDays(7)).minusSeconds(1)).readPostPreview(token(link)))
                .isNotNull();
        assertCode(
                () -> read(NOW.plus(Duration.ofDays(7))).readPostPreview(token(link)),
                PreviewErrorCode.PREVIEW_NOT_FOUND);
        assertCode(() -> read(NOW).readPostPreview("A".repeat(43)), PreviewErrorCode.PREVIEW_NOT_FOUND);
        assertCode(() -> read(NOW).readPostPreview("%".repeat(43)), PreviewErrorCode.PREVIEW_NOT_FOUND);
        assertCode(() -> read(NOW).readPostPreview("A".repeat(42)), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> read(NOW).readPostPreview(null), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void previewToken_isRandomAndHidesTheRawValue() {
        var one = PreviewToken.generate();
        var two = PreviewToken.generate();

        assertThat(one.raw()).isNotEqualTo(two.raw());
        assertThat(one.hash()).hasSize(64).matches("[0-9a-f]+").isEqualTo(PreviewToken.hash(one.raw()));
        assertThat(one.toString()).doesNotContain(one.raw()).contains(one.hash());
    }
}
