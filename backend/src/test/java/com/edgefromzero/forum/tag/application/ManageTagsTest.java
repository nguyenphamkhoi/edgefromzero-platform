package com.edgefromzero.forum.tag.application;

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
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.category.application.StaffActor;
import com.edgefromzero.forum.tag.FakeTagStore;
import com.edgefromzero.forum.tag.domain.Tag;
import com.edgefromzero.forum.tag.domain.TagName;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** FRM-02 rules without Spring or a database; the store, the identity facade and the audit recorder are boundaries. */
class ManageTagsTest {

    private static final Instant NOW = Instant.parse("2026-12-12T05:00:00Z");

    private FakeTagStore store;
    private FakeMemberDirectory members;
    private AuditRecorder audit;
    private ManageTags tags;
    private StaffActor moderator;

    @BeforeEach
    void setUp() {
        store = new FakeTagStore();
        members = new FakeMemberDirectory();
        audit = mock(AuditRecorder.class);
        tags = new ManageTags(store, members, audit, Clock.fixed(NOW, ZoneOffset.UTC));
        moderator = new StaffActor(UUID.randomUUID(), "203.0.113.7");
        members.add(moderator.id(), "modhandle");
    }

    private Tag stored(String name) {
        var tag = Tag.create(UUID.randomUUID(), TagName.of(name), NOW);
        store.put(tag);
        return tag;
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
    void listTags_byNameWithVisibleThreadCounts() {
        var zulu = stored("Zulu");
        var alpha = stored("alpha");
        var hiddenThread = UUID.randomUUID();
        store.threadTags.put(UUID.randomUUID(), new LinkedHashSet<>(List.of(zulu.id(), alpha.id())));
        store.threadTags.put(hiddenThread, new LinkedHashSet<>(List.of(zulu.id())));
        store.hiddenThreads.add(hiddenThread);

        var listed = tags.listTags();

        assertThat(listed).extracting(TagView::slug).containsExactly("alpha", "zulu");
        assertThat(listed).extracting(TagView::threadCount).containsExactly(1L, 1L);
    }

    @Test
    void createTag_valid_isStoredWithItsSlugAndAudited() {
        var view = tags.createTag(moderator, "  Risk   Management ");

        assertThat(view.name()).isEqualTo("Risk Management");
        assertThat(view.slug()).isEqualTo("risk-management");
        assertThat(view.threadCount()).isZero();
        assertThat(store.row(view.id())).isPresent();
        var entry = recorded();
        assertThat(entry.action()).isEqualTo("tag.created");
        assertThat(entry.actorLabel()).isEqualTo("modhandle");
        assertThat(entry.targetType()).isEqualTo("tag");
        assertThat(entry.targetId()).isEqualTo(view.id().toString());
        assertThat(entry.ip()).isEqualTo("203.0.113.7");
        assertThat(entry.before()).isNull();
        assertThat(entry.after()).isEqualTo(Map.of("slug", "risk-management", "name", "Risk Management"));
    }

    @Test
    void createTag_invalidName_isValidationFailedAndWritesNothing() {
        assertCode(() -> tags.createTag(moderator, "x"), CommonErrorCode.VALIDATION_FAILED);
        assertCode(() -> tags.createTag(moderator, "日本語"), CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.writes).isZero();
        verify(audit, never()).record(any(), any());
    }

    @Test
    void createTag_slugTakenOrLostRace_isTagSlugTaken() {
        stored("Risk");

        assertCode(() -> tags.createTag(moderator, "RISK!"), TagErrorCode.TAG_SLUG_TAKEN);
        store.loseNextInsert = true;
        assertCode(() -> tags.createTag(moderator, "Psychology"), TagErrorCode.TAG_SLUG_TAKEN);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void renameTag_newName_keepsTheSlugAndAuditsBeforeAndAfter() {
        var tag = stored("Risk");
        store.threadTags.put(UUID.randomUUID(), new LinkedHashSet<>(List.of(tag.id())));

        var view = tags.renameTag(moderator, tag.id(), "Risk management");

        assertThat(view.slug()).isEqualTo("risk");
        assertThat(view.name()).isEqualTo("Risk management");
        assertThat(view.threadCount()).isEqualTo(1);
        var entry = recorded();
        assertThat(entry.action()).isEqualTo("tag.renamed");
        assertThat(entry.before()).isEqualTo(Map.of("name", "Risk"));
        assertThat(entry.after()).isEqualTo(Map.of("name", "Risk management"));
    }

    @Test
    void renameTag_sameName_writesNothingAndRecordsNoAudit() {
        var tag = stored("Risk");

        tags.renameTag(moderator, tag.id(), " Risk ");

        assertThat(store.writes).isZero();
        verify(audit, never()).record(any(), any());
    }

    @Test
    void renameTag_toTheNameOfAnotherTag_isTagSlugTaken_unknownIsTagNotFound() {
        var risk = stored("Risk");
        stored("Psychology");

        assertCode(() -> tags.renameTag(moderator, risk.id(), "psychology"), TagErrorCode.TAG_SLUG_TAKEN);
        assertCode(() -> tags.renameTag(moderator, UUID.randomUUID(), "Anything"), TagErrorCode.TAG_NOT_FOUND);
        assertCode(() -> tags.renameTag(moderator, risk.id(), "r"), CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.row(risk.id()).orElseThrow().name()).isEqualTo("Risk");
    }

    @Test
    void deleteTag_known_removesItFromEveryThreadAndAudits() {
        var risk = stored("Risk");
        var other = stored("Other");
        var thread = UUID.randomUUID();
        store.threadTags.put(thread, new LinkedHashSet<>(List.of(risk.id(), other.id())));

        tags.deleteTag(moderator, risk.id());

        assertThat(store.row(risk.id())).isEmpty();
        assertThat(store.threadTags.get(thread)).containsExactly(other.id());
        var entry = recorded();
        assertThat(entry.action()).isEqualTo("tag.deleted");
        assertThat(entry.before()).isEqualTo(Map.of("slug", "risk", "name", "Risk"));
        assertThat(entry.after()).isNull();
    }

    @Test
    void deleteTag_unknown_isTagNotFound() {
        assertCode(() -> tags.deleteTag(moderator, UUID.randomUUID()), TagErrorCode.TAG_NOT_FOUND);
    }
}
