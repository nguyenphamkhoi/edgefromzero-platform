package com.edgefromzero.forum.category.application;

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
import com.edgefromzero.forum.category.FakeCategoryStore;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.category.domain.SystemKey;
import com.edgefromzero.forum.category.domain.WhoCanStart;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** FRM-01 rules without Spring or a database; the store, the identity facade and the audit recorder are boundaries. */
class ManageCategoriesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private FakeCategoryStore store;
    private FakeMemberDirectory members;
    private AuditRecorder audit;
    private ManageCategories categories;
    private StaffActor admin;
    private Category blogDiscussions;

    @BeforeEach
    void setUp() {
        store = new FakeCategoryStore();
        members = new FakeMemberDirectory();
        audit = mock(AuditRecorder.class);
        categories = new ManageCategories(store, members, audit, Clock.fixed(NOW, ZoneOffset.UTC));
        admin = new StaffActor(UUID.randomUUID(), "203.0.113.7");
        members.add(admin.id(), "adminhandle");
        blogDiscussions = new Category(
                UUID.randomUUID(),
                "blog-discussions",
                CategoryDetails.of("Blog discussions", "Posts", 0, "#2563eb", "STAFF", false),
                SystemKey.BLOG_DISCUSSIONS,
                NOW,
                NOW,
                0);
        store.put(blogDiscussions);
    }

    private static CategoryCommand command(String name, int position) {
        return new CategoryCommand(name, " About " + name + " ", position, "#AABBCC", "EVERYONE", true);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private AuditEntry recorded() {
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("forum"), entry.capture());
        return entry.getValue();
    }

    @Test
    void createCategory_valid_isStoredAuditedAndAnswered() {
        var view = categories.createCategory(admin, "strategy", command("Strategy", 5));

        assertThat(view.slug()).isEqualTo("strategy");
        assertThat(view.name()).isEqualTo("Strategy");
        assertThat(view.description()).isEqualTo("About Strategy");
        assertThat(view.colour()).isEqualTo("#aabbcc");
        assertThat(view.whoCanStart()).isEqualTo(WhoCanStart.EVERYONE);
        assertThat(view.qaMode()).isTrue();
        assertThat(view.system()).isFalse();
        assertThat(view.position()).isEqualTo(5);
        assertThat(view.version()).isZero();
        assertThat(view.threadCount()).isZero();
        assertThat(view.latest()).isNull();
        assertThat(store.row(view.id())).isPresent();
        var entry = recorded();
        assertThat(entry.action()).isEqualTo("category.created");
        assertThat(entry.actorId()).isEqualTo(admin.id());
        assertThat(entry.actorLabel()).isEqualTo("adminhandle");
        assertThat(entry.targetType()).isEqualTo("category");
        assertThat(entry.targetId()).isEqualTo(view.id().toString());
        assertThat(entry.ip()).isEqualTo("203.0.113.7");
        assertThat(entry.before()).isNull();
        assertThat(entry.after()).containsEntry("slug", "strategy").containsEntry("qaMode", true);
        assertThat(entry.occurredAt()).isEqualTo(NOW);
    }

    @Test
    void createCategory_actorUnknownToTheDirectory_isLabelledByItsId() {
        var ghost = new StaffActor(UUID.randomUUID(), null);

        categories.createCategory(ghost, "strategy", command("Strategy", 5));

        assertThat(recorded().actorLabel()).isEqualTo(ghost.id().toString());
    }

    @Test
    void createCategory_invalidFieldsOrSlug_isValidationFailedAndWritesNothing() {
        assertCode(
                () -> categories.createCategory(admin, "Bad Slug", command("Strategy", 5)),
                CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> categories.createCategory(admin, "strategy", command("S", 5)), CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> categories.createCategory(admin, "strategy", command("Strategy", 10_000)),
                CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.writes).isZero();
        verify(audit, never()).record(any(), any());
    }

    @Test
    void createCategory_takenSlug_isSlugTaken() {
        assertCode(
                () -> categories.createCategory(admin, "blog-discussions", command("Strategy", 5)),
                CategoryErrorCode.CATEGORY_SLUG_TAKEN);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void createCategory_slugRaceLost_isSlugTaken() {
        store.loseNextSlugRace = true;

        assertCode(
                () -> categories.createCategory(admin, "strategy", command("Strategy", 5)),
                CategoryErrorCode.CATEGORY_SLUG_TAKEN);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void listCategories_byPositionThenName_publicWithoutStaffFields() {
        categories.createCategory(admin, "zeta", command("Zeta", 1));
        categories.createCategory(admin, "alpha", command("Alpha", 1));
        categories.createCategory(admin, "first", command("First", 0));

        var listed = categories.listPublicCategories();

        assertThat(listed).extracting(CategoryView::slug).containsExactly("blog-discussions", "first", "alpha", "zeta");
        assertThat(listed.get(0).system()).isTrue();
        assertThat(listed.get(0).threadCount()).isZero();
        assertThat(listed.get(0).latest()).isNull();
        assertThat(categories.listAdminCategories())
                .extracting(AdminCategoryView::position)
                .containsExactly(0, 0, 1, 1);
    }

    @Test
    void updateCategory_changedFields_isWrittenAuditedWithTheChangesAndRaisesTheVersion() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));
        org.mockito.Mockito.clearInvocations(audit);

        var updated = categories.updateCategory(
                admin, created.id(), 0, new CategoryCommand("Systems", null, 5, "#aabbcc", "STAFF", true));

        assertThat(updated.name()).isEqualTo("Systems");
        assertThat(updated.description()).isNull();
        assertThat(updated.whoCanStart()).isEqualTo(WhoCanStart.STAFF);
        assertThat(updated.slug()).isEqualTo("strategy");
        assertThat(updated.version()).isEqualTo(1);
        assertThat(store.row(created.id()).orElseThrow().version()).isEqualTo(1);
        var entry = recorded();
        assertThat(entry.action()).isEqualTo("category.updated");
        assertThat(entry.before())
                .containsOnlyKeys("name", "description", "whoCanStart")
                .containsEntry("name", "Strategy");
        assertThat(entry.after()).containsEntry("name", "Systems").containsEntry("description", null);
    }

    @Test
    void updateCategory_nothingChanged_writesAndRecordsNothing() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));
        org.mockito.Mockito.clearInvocations(audit);
        var writes = store.writes;

        var same = categories.updateCategory(admin, created.id(), 0, command("Strategy", 5));

        assertThat(same.version()).isZero();
        assertThat(store.writes).isEqualTo(writes);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void updateCategory_staleVersion_isConflict() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));

        assertCode(
                () -> categories.updateCategory(admin, created.id(), 3, command("Systems", 5)),
                CommonErrorCode.CONFLICT);
    }

    @Test
    void updateCategory_concurrentEditWins_isConflict() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));
        org.mockito.Mockito.clearInvocations(audit);
        store.loseNextUpdate = true;

        assertCode(
                () -> categories.updateCategory(admin, created.id(), 0, command("Systems", 5)),
                CommonErrorCode.CONFLICT);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void updateCategory_unknownId_isNotFound_andInvalidIsValidationFailed() {
        assertCode(
                () -> categories.updateCategory(admin, UUID.randomUUID(), 0, command("Systems", 5)),
                CategoryErrorCode.CATEGORY_NOT_FOUND);
        assertCode(
                () -> categories.updateCategory(admin, blogDiscussions.id(), 0, command("S", 5)),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void updateCategory_systemCategory_editsNameButNotWhoCanStartOrQaMode() {
        var renamed = categories.updateCategory(
                admin,
                blogDiscussions.id(),
                0,
                new CategoryCommand("Post comments", "Posts", 3, "#2563eb", "STAFF", false));

        assertThat(renamed.name()).isEqualTo("Post comments");
        assertThat(renamed.system()).isTrue();
        assertCode(
                () -> categories.updateCategory(
                        admin,
                        blogDiscussions.id(),
                        1,
                        new CategoryCommand("Post comments", "Posts", 3, "#2563eb", "EVERYONE", false)),
                CategoryErrorCode.CATEGORY_SYSTEM_PROTECTED);
        assertCode(
                () -> categories.updateCategory(
                        admin,
                        blogDiscussions.id(),
                        1,
                        new CategoryCommand("Post comments", "Posts", 3, "#2563eb", "STAFF", true)),
                CategoryErrorCode.CATEGORY_SYSTEM_PROTECTED);
    }

    @Test
    void deleteCategory_ordinary_isDeletedAndAuditedWithItsFields() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));
        org.mockito.Mockito.clearInvocations(audit);

        categories.deleteCategory(admin, created.id());

        assertThat(store.row(created.id())).isEmpty();
        var entry = recorded();
        assertThat(entry.action()).isEqualTo("category.deleted");
        assertThat(entry.before()).containsEntry("slug", "strategy").containsEntry("name", "Strategy");
        assertThat(entry.after()).isNull();
    }

    @Test
    void deleteCategory_systemCategory_isProtected() {
        assertCode(
                () -> categories.deleteCategory(admin, blogDiscussions.id()),
                CategoryErrorCode.CATEGORY_SYSTEM_PROTECTED);
        assertThat(store.row(blogDiscussions.id())).isPresent();
        verify(audit, never()).record(any(), any());
    }

    @Test
    void deleteCategory_unknownId_isNotFound() {
        assertCode(() -> categories.deleteCategory(admin, UUID.randomUUID()), CategoryErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    void listCategories_withThreads_carriesTheCountAndLatestThread() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));
        var latest = new LatestThread(7, "my-thread", "My thread title", NOW);
        store.activity.put(created.id(), new CategoryStore.Activity(3, latest));

        var listed = categories.listPublicCategories();

        var strategy = listed.stream()
                .filter(c -> c.slug().equals("strategy"))
                .findFirst()
                .orElseThrow();
        assertThat(strategy.threadCount()).isEqualTo(3);
        assertThat(strategy.latest()).isEqualTo(latest);
        assertThat(categories.listAdminCategories())
                .filteredOn(c -> c.slug().equals("strategy"))
                .singleElement()
                .satisfies(c -> assertThat(c.threadCount()).isEqualTo(3));
    }

    @Test
    void deleteCategory_withThreads_isNotEmptyAndKeepsIt() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));
        org.mockito.Mockito.clearInvocations(audit);
        store.withThreads.add(created.id());

        assertCode(() -> categories.deleteCategory(admin, created.id()), CategoryErrorCode.CATEGORY_NOT_EMPTY);

        assertThat(store.row(created.id())).isPresent();
        verify(audit, never()).record(any(), any());
    }

    @Test
    void deleteCategory_threadStartedAfterTheCheck_isNotEmpty() {
        var created = categories.createCategory(admin, "strategy", command("Strategy", 5));
        store.threadStartedBeforeDelete = true;

        assertCode(() -> categories.deleteCategory(admin, created.id()), CategoryErrorCode.CATEGORY_NOT_EMPTY);

        assertThat(store.row(created.id())).isPresent();
    }
}
