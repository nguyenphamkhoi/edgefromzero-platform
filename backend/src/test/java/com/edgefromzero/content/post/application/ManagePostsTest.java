package com.edgefromzero.content.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.storage.StorageErrorCode;
import com.edgefromzero.content.post.FakeMemberDirectory;
import com.edgefromzero.content.post.FakePostImageStore;
import com.edgefromzero.content.post.FakePostRevisionStore;
import com.edgefromzero.content.post.FakePostStore;
import com.edgefromzero.content.post.RecordingRevisionHook;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.post.domain.RevisionReason;
import com.edgefromzero.content.topic.FakeTopicStore;
import com.edgefromzero.content.view.FakeViewStore;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ManagePostsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    private FakePostStore store;
    private FakeTopicStore topics;
    private FakeMemberDirectory members;
    private ManagePosts posts;
    private RecordingRevisionHook revisions;
    private FakePostRevisionStore revisionStore;
    private FakePostImageStore images;
    private FakeViewStore views;
    private Editor ada;
    private Editor bob;
    private Editor admin;

    @BeforeEach
    void setUp() {
        store = new FakePostStore();
        topics = new FakeTopicStore();
        members = new FakeMemberDirectory();
        revisions = new RecordingRevisionHook();
        revisionStore = new FakePostRevisionStore(store);
        images = new FakePostImageStore();
        views = new FakeViewStore();
        posts = new ManagePosts(
                store,
                topics,
                new HtmlSanitizer(),
                members,
                revisions,
                revisionStore,
                images,
                views,
                Clock.fixed(NOW, ZoneOffset.UTC));
        ada = new Editor(UUID.randomUUID(), false);
        bob = new Editor(UUID.randomUUID(), false);
        admin = new Editor(UUID.randomUUID(), true);
        members.add(ada.id(), "ada");
        members.add(bob.id(), "bob");
    }

    private static PostCommand command(String title) {
        return new PostCommand(
                title,
                EXCERPT,
                "article",
                null,
                "<p>Body<script>x()</script></p>",
                List.of("Risk", "Python"),
                null,
                null,
                null,
                null);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void createPost_valid_isASanitizedDraftOfTheCallerWithTopicsAndAuthor() {
        var view = posts.createPost(ada, command("Position Sizing 101"));

        assertThat(view.slug()).isEqualTo("position-sizing-101");
        assertThat(view.status()).isEqualTo(PostStatus.DRAFT);
        assertThat(view.bodyHtml()).isEqualTo("<p>Body</p>");
        assertThat(view.kind()).isEqualTo("article");
        assertThat(view.topics()).extracting(TopicView::slug).containsExactly("python", "risk");
        assertThat(view.author().handle()).isEqualTo("ada");
        assertThat(view.version()).isZero();
        assertThat(view.createdAt()).isEqualTo(NOW);
        assertThat(store.get(view.id()).body().text()).isEqualTo("Body");
        assertThat(store.get(view.id()).authorId()).isEqualTo(ada.id());
    }

    @Test
    void createPost_titleClash_getsTheNextFreeSuffix() {
        posts.createPost(ada, command("Risk"));
        posts.createPost(ada, command("Risk!"));

        var third = posts.createPost(bob, command("risk"));

        assertThat(third.slug()).isEqualTo("risk-3");
    }

    @Test
    void createPost_titleOfAnOldSlugThatStillRedirects_getsTheNextFreeSuffix() {
        store.redirectSources.add("/posts/old-name/");

        assertThat(posts.createPost(ada, command("Old name")).slug()).isEqualTo("old-name-2");
    }

    @Test
    void createPost_lostSlugRace_isSlugTaken() {
        store.raceSlug = "risk";

        assertCode(() -> posts.createPost(ada, command("Risk")), PostErrorCode.SLUG_TAKEN);
    }

    @Test
    void createPost_invalidFields_isValidationFailed() {
        var gotcha = new PostCommand("T", EXCERPT, "gotcha", null, "<p>x</p>", List.of("Risk"), null, null, null, null);
        var noTopics = new PostCommand("T", EXCERPT, "article", null, "<p>x</p>", List.of(), null, null, null, null);
        var tooLong = new PostCommand(
                "T", EXCERPT, "article", null, "a".repeat(300_001), List.of("Risk"), null, null, null, null);

        assertCode(() -> posts.createPost(ada, gotcha), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.createPost(ada, noTopics), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.createPost(ada, tooLong), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.createPost(ada, command("!!!")), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void createPost_coverKey_onlyUnderPublicContent() {
        var ok = new PostCommand(
                "T",
                EXCERPT,
                "article",
                null,
                "<p>x</p>",
                List.of("Risk"),
                "public/content/2026/abc-1.png",
                "Alt",
                null,
                null);
        var otherModule = new PostCommand(
                "T",
                EXCERPT,
                "article",
                null,
                "<p>x</p>",
                List.of("Risk"),
                "public/identity/avatars/2026/a.png",
                "Alt",
                null,
                null);
        var privateArea = new PostCommand(
                "T",
                EXCERPT,
                "article",
                null,
                "<p>x</p>",
                List.of("Risk"),
                "private/content/2026/a.png",
                "Alt",
                null,
                null);
        var traversal = new PostCommand(
                "T",
                EXCERPT,
                "article",
                null,
                "<p>x</p>",
                List.of("Risk"),
                "public/content/../x.png",
                "Alt",
                null,
                null);

        assertCode(() -> posts.createPost(ada, ok), CommonErrorCode.VALIDATION_FAILED);
        images.put("public/content/2026/abc-1.png", ada.id().toString(), 10);
        var created = posts.createPost(ada, ok);
        assertThat(created.coverKey()).isEqualTo("public/content/2026/abc-1.png");
        assertThat(images.find("public/content/2026/abc-1.png").postId()).isEqualTo(created.id());
        assertCode(() -> posts.createPost(ada, otherModule), StorageErrorCode.STORAGE_KEY_INVALID);
        assertCode(() -> posts.createPost(ada, privateArea), StorageErrorCode.STORAGE_KEY_INVALID);
        assertCode(() -> posts.createPost(ada, traversal), StorageErrorCode.STORAGE_KEY_INVALID);
    }

    @Test
    void editPost_ownPost_replacesFieldsRaisesVersionAndFollowsTheTitle() {
        var created = posts.createPost(ada, command("Old title"));
        var edit = new PostCommand(
                "New title",
                EXCERPT,
                "gotcha",
                "KeyError: 'x'",
                "<p>New</p>",
                List.of("Errors"),
                null,
                null,
                "dQw4w9WgXcQ",
                "v1.0");

        var edited = posts.editPost(ada, created.id(), 0, edit);

        assertThat(edited.slug()).isEqualTo("new-title");
        assertThat(edited.title()).isEqualTo("New title");
        assertThat(edited.errorText()).isEqualTo("KeyError: 'x'");
        assertThat(edited.topics()).extracting(TopicView::name).containsExactly("Errors");
        assertThat(edited.version()).isEqualTo(1);
        assertThat(store.get(created.id()).version()).isEqualTo(1);
    }

    @Test
    void editPost_sameTitle_keepsTheSlug_slugOfItselfIsFree() {
        var created = posts.createPost(ada, command("Risk"));

        var edited = posts.editPost(ada, created.id(), 0, command("Risk!"));

        assertThat(edited.slug()).isEqualTo("risk");
    }

    @Test
    void editPost_staleVersion_isVersionConflict() {
        var created = posts.createPost(ada, command("Risk"));
        posts.editPost(ada, created.id(), 0, command("Risk two"));

        assertCode(
                () -> posts.editPost(ada, created.id(), 0, command("Risk three")), PostErrorCode.POST_VERSION_CONFLICT);
    }

    @Test
    void editPost_anotherAuthorsPost_isNotFound_publisherMayEdit() {
        var created = posts.createPost(ada, command("Risk"));

        assertCode(() -> posts.editPost(bob, created.id(), 0, command("Mine")), CommonErrorCode.NOT_FOUND);
        assertCode(() -> posts.editPost(bob, UUID.randomUUID(), 0, command("Mine")), CommonErrorCode.NOT_FOUND);
        assertThat(posts.editPost(admin, created.id(), 0, command("Edited"))
                        .author()
                        .handle())
                .isEqualTo("ada");
    }

    @Test
    void editPost_lostSlugRace_isSlugTaken() {
        var created = posts.createPost(ada, command("Risk"));
        store.raceSlug = "other";

        assertCode(() -> posts.editPost(ada, created.id(), 0, command("Other")), PostErrorCode.SLUG_TAKEN);
    }

    @Test
    void editPost_inReviewOrScheduled_isNotEditable() {
        var created = posts.createPost(ada, command("Locked"));
        var post = store.get(created.id());
        post.submit(NOW);
        store.put(post);

        assertCode(() -> posts.editPost(ada, created.id(), 0, command("Locked")), PostErrorCode.POST_NOT_EDITABLE);
        post.schedule(NOW.plusSeconds(60), NOW);
        store.put(post);
        assertCode(() -> posts.editPost(admin, created.id(), 0, command("Locked")), PostErrorCode.POST_NOT_EDITABLE);
        assertThat(revisions.calls).isEmpty();
    }

    @Test
    void editPost_published_isLiveKeepsTheFrozenSlugAndCallsTheHook() {
        var created = posts.createPost(ada, command("Live"));
        var post = store.get(created.id());
        post.submit(NOW);
        post.approveNow(NOW);
        store.put(post);

        var edited = posts.editPost(ada, created.id(), 0, command("Live renamed"));

        assertThat(edited.status()).isEqualTo(PostStatus.PUBLISHED);
        assertThat(edited.slug()).isEqualTo("live");
        assertThat(edited.title()).isEqualTo("Live renamed");
        assertThat(edited.updatedContentAt()).isEqualTo(NOW);
        assertThat(revisions.calls).containsExactly("published-edit:" + created.id());
    }

    @Test
    void editPost_draft_doesNotCallTheHook() {
        var created = posts.createPost(ada, command("Quiet"));

        posts.editPost(ada, created.id(), 0, command("Quiet two"));

        assertThat(revisions.calls).isEmpty();
        assertThat(store.get(created.id()).updatedContentAt()).isNull();
    }

    @Test
    void findPost_ownOrPublisher_elseNotFound() {
        var created = posts.createPost(ada, command("Risk"));

        assertThat(posts.findPost(ada, created.id()).bodyHtml()).isEqualTo("<p>Body</p>");
        assertThat(posts.findPost(admin, created.id()).id()).isEqualTo(created.id());
        assertCode(() -> posts.findPost(bob, created.id()), CommonErrorCode.NOT_FOUND);
    }

    @Test
    void findPost_deletedAuthor_showsNoAuthor() {
        var created = posts.createPost(ada, command("Risk"));
        new PostAuthorErasure(store).eraseAuthor(ada.id());

        assertThat(posts.findPost(admin, created.id()).author()).isNull();
    }

    @Test
    void searchStaffPosts_mine_onlyOwnNewestFirst_oneDirectoryCallPerPage() {
        posts.createPost(ada, command("Alpha"));
        posts.createPost(bob, command("Beta"));
        posts.createPost(ada, command("Gamma"));
        members.calls = 0;

        var page = posts.searchStaffPosts(ada, null, null, null, 0, 25);

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(PostListItem::title).containsExactlyInAnyOrder("Alpha", "Gamma");
        assertThat(page.items())
                .allSatisfy(item -> assertThat(item.author().handle()).isEqualTo("ada"));
        assertThat(page.items().get(0).topics()).hasSize(2);
        assertThat(members.calls).isEqualTo(1);
    }

    @Test
    void searchStaffPosts_views_dailyTotalsPlusRawRowsInOneCallPerPage() {
        var alpha = posts.createPost(ada, command("Alpha"));
        var gamma = posts.createPost(ada, command("Gamma"));
        var yesterday = LocalDate.of(2026, 12, 11);
        views.daily.put(new FakeViewStore.Daily(alpha.id(), yesterday), 5L);
        views.recordView(alpha.id(), yesterday.plusDays(1), "a".repeat(64));
        views.recordView(alpha.id(), yesterday.plusDays(1), "b".repeat(64));

        var page = posts.searchStaffPosts(ada, null, null, null, 0, 25);

        assertThat(page.items())
                .extracting(PostListItem::id, PostListItem::views)
                .containsExactlyInAnyOrder(tuple(alpha.id(), 7L), tuple(gamma.id(), 0L));
        assertThat(views.totalsCalls).isEqualTo(1);
    }

    @Test
    void searchStaffPosts_allWithFilters_forPublisher() {
        posts.createPost(ada, command("Risk basics"));
        posts.createPost(bob, command("Python RISK"));
        posts.createPost(bob, command("Other"));

        var page = posts.searchStaffPosts(admin, "all", "DRAFT", " risk ", 0, 1);

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).hasSize(1);
        assertThat(page.size()).isEqualTo(1);
        assertThat(posts.searchStaffPosts(admin, "all", "PUBLISHED", null, 0, 25)
                        .total())
                .isZero();
    }

    @Test
    void searchStaffPosts_allWithoutPublish_isForbidden() {
        assertCode(() -> posts.searchStaffPosts(ada, "all", null, null, 0, 25), CommonErrorCode.FORBIDDEN);
    }

    @Test
    void searchStaffPosts_badParameters_areValidationFailed() {
        assertCode(
                () -> posts.searchStaffPosts(ada, "everything", null, null, 0, 25), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.searchStaffPosts(ada, "mine", "LIVE", null, 0, 25), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.searchStaffPosts(ada, "mine", null, null, -1, 25), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.searchStaffPosts(ada, "mine", null, null, 0, 101), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.searchStaffPosts(ada, "mine", null, null, 0, 0), CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> posts.searchStaffPosts(ada, "mine", null, "q".repeat(101), 0, 25),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void searchStaffPosts_emptyPage_asksTheDirectoryNothing() {
        members.calls = 0;

        var page = posts.searchStaffPosts(ada, "mine", "", "  ", 0, 25);

        assertThat(page.items()).isEmpty();
        assertThat(members.calls).isZero();
    }

    @Test
    void postExport_returnsTheMembersPostsOnlyWithTheirRevisions() {
        var alpha = posts.createPost(ada, command("Alpha"));
        posts.createPost(bob, command("Beta"));
        revisionStore.append(
                store.get(alpha.id()), RevisionReason.SUBMIT, ada.id().toString(), NOW);

        var exported = new PostExport(store, revisionStore).postsOf(ada.id());

        assertThat(exported).singleElement().satisfies(post -> {
            assertThat(post.title()).isEqualTo("Alpha");
            assertThat(post.bodyHtml()).isEqualTo("<p>Body</p>");
            assertThat(post.status()).isEqualTo(PostStatus.DRAFT);
            assertThat(post.revisions()).singleElement().satisfies(revision -> {
                assertThat(revision.number()).isEqualTo(1);
                assertThat(revision.reason()).isEqualTo(RevisionReason.SUBMIT);
                assertThat(revision.bodyHtml()).isEqualTo("<p>Body</p>");
            });
        });
    }

    // --- CMS-03: restore and the Review comment

    /** A Post of Ada's with one stored Revision 1 titled "Old title" and its own body. */
    private UUID withRevision(String title) {
        var created = posts.createPost(ada, command(title));
        var old = PostContent.of(
                "Old title", EXCERPT.replace("long", "lengthy"), "article", null, null, null, null, null);
        var post = store.get(created.id());
        var snapshot = new Post(
                post.id(),
                post.slug(),
                old,
                new PostBody("<p>Old body<script>x()</script></p>", "Old body"),
                post.status(),
                post.authorId(),
                null,
                null,
                null,
                false,
                null,
                NOW,
                NOW,
                0);
        revisionStore.append(snapshot, RevisionReason.SUBMIT, ada.id().toString(), NOW);
        return created.id();
    }

    @Test
    void restorePostRevision_draft_copiesTitleExcerptAndSanitizedBodyKeepsTheRest() {
        var id = withRevision("Current title");

        var restored = posts.restorePostRevision(ada, id, 1, 0);

        assertThat(restored.title()).isEqualTo("Old title");
        assertThat(restored.excerpt()).isEqualTo(EXCERPT.replace("long", "lengthy"));
        assertThat(restored.bodyHtml()).isEqualTo("<p>Old body</p>");
        assertThat(restored.slug()).isEqualTo("old-title");
        assertThat(restored.topics()).extracting(TopicView::name).containsExactlyInAnyOrder("Risk", "Python");
        assertThat(restored.kind()).isEqualTo("article");
        assertThat(restored.version()).isEqualTo(1);
        assertThat(restored.updatedContentAt()).isNull();
        assertThat(revisions.calls).containsExactly("restored:" + id);
    }

    @Test
    void restorePostRevision_published_isALiveEditWithTheFrozenSlug() {
        var id = withRevision("Live now");
        var post = store.get(id);
        post.submit(NOW);
        post.approveNow(NOW);
        store.put(post);

        var restored = posts.restorePostRevision(admin, id, 1, 0);

        assertThat(restored.status()).isEqualTo(PostStatus.PUBLISHED);
        assertThat(restored.slug()).isEqualTo("live-now");
        assertThat(restored.title()).isEqualTo("Old title");
        assertThat(restored.updatedContentAt()).isEqualTo(NOW);
        assertThat(revisions.calls).containsExactly("restored:" + id);
    }

    @Test
    void restorePostRevision_refusals() {
        var id = withRevision("Refused");

        assertCode(() -> posts.restorePostRevision(ada, id, 2, 0), CommonErrorCode.NOT_FOUND);
        assertCode(() -> posts.restorePostRevision(bob, id, 1, 0), CommonErrorCode.NOT_FOUND);
        assertCode(() -> posts.restorePostRevision(ada, id, 1, 7), PostErrorCode.POST_VERSION_CONFLICT);
        var post = store.get(id);
        post.submit(NOW);
        store.put(post);
        assertCode(() -> posts.restorePostRevision(ada, id, 1, 0), PostErrorCode.POST_NOT_EDITABLE);
        assertThat(revisions.calls).isEmpty();
    }

    @Test
    void findPost_sentBackDraft_showsTheReviewCommentOnlyWhileDraft() {
        var id = withRevision("Commented");
        revisionStore.commentNewestSubmit(id, "Shorten the intro.", "admin", NOW);

        assertThat(posts.findPost(ada, id).reviewComment()).isEqualTo("Shorten the intro.");
        var post = store.get(id);
        post.submit(NOW);
        store.put(post);
        assertThat(posts.findPost(ada, id).reviewComment()).isNull();
    }

    private static PostCommand withBody(String title, String html) {
        return new PostCommand(title, EXCERPT, "article", null, html, List.of("Risk"), null, null, null, null);
    }

    @Test
    void createPost_bodyImageOutsidePostImages_isValidationFailed() {
        var outside = withBody("Outside", "<p>x</p><img src=\"https://example.com/a.png\" alt=\"a\">");
        var otherModule = withBody("Other", "<p>x</p><img src=\"/media/forum/2026/a.png\" alt=\"a\">");

        assertCode(() -> posts.createPost(ada, outside), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> posts.createPost(ada, otherModule), CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void createPost_bodyImages_areAttachedToThePostOnce() {
        images.put("public/content/2026/a1.png", ada.id().toString(), 10);
        images.put("public/content/2026/b2.jpg", ada.id().toString(), 10);
        var html = "<p>x</p><img src=\"/media/content/2026/a1.png\"><img src=\"/media/content/2026/b2.jpg\" alt=\"b\">";

        var draft = posts.createPost(ada, withBody("Pictures", html));
        var other =
                posts.createPost(bob, withBody("Copy", "<p>y</p><img src=\"/media/content/2026/a1.png\" alt=\"a\">"));

        assertThat(images.find("public/content/2026/a1.png").postId()).isEqualTo(draft.id());
        assertThat(images.find("public/content/2026/b2.jpg").postId()).isEqualTo(draft.id());
        assertThat(other.id()).isNotEqualTo(draft.id());
    }

    @Test
    void editPost_publishedWithImageWithoutAlt_isAltMissing_draftMayKeepIt() {
        var noAlt = "<p>x</p><img src=\"/media/content/2026/a1.png\" alt=\" \">";
        var draft = posts.createPost(ada, command("Draft pictures"));
        assertThat(posts.editPost(ada, draft.id(), 0, withBody("Draft pictures", noAlt))
                        .bodyHtml())
                .contains("/media/content/2026/a1.png");

        var created = posts.createPost(ada, command("Live pictures"));
        var post = store.get(created.id());
        post.submit(NOW);
        post.approveNow(NOW);
        store.put(post);

        assertCode(
                () -> posts.editPost(ada, created.id(), 0, withBody("Live pictures", noAlt)),
                PostErrorCode.POST_IMAGE_ALT_MISSING);
        assertThat(revisions.calls).isEmpty();
    }
}
