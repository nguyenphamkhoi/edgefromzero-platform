package com.edgefromzero.forum.thread.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.forum.antispam.FakeForumImageStore;
import com.edgefromzero.forum.antispam.FakePostingStore;
import com.edgefromzero.forum.antispam.application.PostingGuard;
import com.edgefromzero.forum.category.FakeCategoryStore;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.history.FakeRevisionStore;
import com.edgefromzero.forum.history.application.EditHistory;
import com.edgefromzero.forum.mention.FakeMentionStore;
import com.edgefromzero.forum.mention.application.MentionEvents;
import com.edgefromzero.forum.mention.application.Mentions;
import com.edgefromzero.forum.mention.domain.MentionTarget;
import com.edgefromzero.forum.reaction.FakeReactionStore;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.readtracking.FakeMemberActivityStore;
import com.edgefromzero.forum.readtracking.FakeReadStateStore;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.subscription.FakeSubscriptionStore;
import com.edgefromzero.forum.subscription.application.RecipientPicker;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import com.edgefromzero.forum.tag.FakeTagStore;
import com.edgefromzero.forum.tag.application.ThreadTag;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.tag.domain.Tag;
import com.edgefromzero.forum.tag.domain.TagName;
import com.edgefromzero.forum.thread.FakeAcceptedAnswerStore;
import com.edgefromzero.forum.thread.FakeThreadStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.testsupport.FakeSiteSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ManageThreadsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final String BODY = "<p>How much do you <b>risk</b> per trade?</p>";

    private FakeThreadStore store;
    private FakeCategoryStore categories;
    private FakeTagStore tags;
    private FakeMemberDirectory members;
    private AuditRecorder audit;
    private MovableClock clock;
    private FakeSubscriptionStore subscriptions;
    private FakeMentionStore mentions;
    private OutboxPublisher outbox;
    private FakeReadStateStore readStates;
    private ManageThreads threads;
    private Category open;
    private Category staffOnly;
    private ForumActor ada;
    private ForumActor bob;
    private ForumActor moderator;

    /** A clock the test moves forward, as {@code Clock.fixed} cannot. */
    private static final class MovableClock extends Clock {
        private Instant now = NOW;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        store = new FakeThreadStore();
        categories = new FakeCategoryStore();
        tags = new FakeTagStore();
        members = new FakeMemberDirectory();
        audit = mock(AuditRecorder.class);
        clock = new MovableClock();
        subscriptions = new FakeSubscriptionStore();
        mentions = new FakeMentionStore();
        outbox = mock(OutboxPublisher.class);
        var threadTags = new ThreadTags(tags);
        readStates = new FakeReadStateStore();
        var reads = new ReadTracking(readStates, new FakeMemberActivityStore(), clock);
        threads = new ManageThreads(
                store,
                categories,
                new ForumWriters(members),
                threadTags,
                new HtmlSanitizer(),
                new AcceptedAnswerViews(
                        new FakeAcceptedAnswerStore(), members, new PostReactions(new FakeReactionStore()), threadTags),
                audit,
                new Subscriptions(subscriptions, clock),
                new Mentions(mentions, members, new RecipientPicker(subscriptions), outbox, clock),
                reads,
                new EditHistory(new FakeRevisionStore()),
                new PostingGuard(
                        new FakeSiteSettings(),
                        new FakePostingStore(),
                        new FakeForumImageStore(),
                        (token, ip) -> true,
                        clock),
                clock);
        open = Category.create(
                UUID.randomUUID(),
                "strategy",
                CategoryDetails.of("Strategy", null, 0, "#aabbcc", "EVERYONE", false),
                NOW);
        staffOnly = Category.create(
                UUID.randomUUID(), "news", CategoryDetails.of("News", null, 1, "#aabbcc", "STAFF", false), NOW);
        categories.put(open);
        categories.put(staffOnly);
        ada = member("ada", false);
        bob = member("bob", false);
        moderator = member("mod", true);
    }

    private ForumActor member(String handle, boolean moderates) {
        var id = UUID.randomUUID();
        members.add(id, handle);
        return new ForumActor(id, moderates, "203.0.113.9");
    }

    private void mute(ForumActor actor) {
        members.put(new MemberDirectory.Member(
                actor.id(), "muted", "Muted", null, 0, Set.of("MEMBER"), NOW.plus(Duration.ofDays(1))));
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    private StartedThread start(ForumActor actor, String title) {
        return threads.startThread(actor, open.id(), title, BODY, null);
    }

    @Test
    void startThread_valid_isStoredVisibleNumberedWithSanitizedBody() {
        var started = start(ada, "  How much do you risk per trade?  ");

        assertThat(started.number()).isEqualTo(1);
        assertThat(started.slug()).isEqualTo("how-much-do-you-risk-per-trade");
        var row = store.row(1).orElseThrow();
        assertThat(row.authorId()).isEqualTo(ada.id());
        assertThat(row.categoryId()).isEqualTo(open.id());
        assertThat(row.content().title()).isEqualTo("How much do you risk per trade?");
        assertThat(row.content().bodyText()).isEqualTo("How much do you risk per trade?");
        assertThat(start(bob, "A second thread in here").number()).isEqualTo(2);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void startThread_autoWatch_makesTheAuthorWatchingUnlessTurnedOff() {
        subscriptions.saveAutoWatch(bob.id(), false, NOW);

        start(ada, "How much do you risk per trade?");
        start(bob, "What is your stop loss rule?");

        var adaThread = store.row(1).orElseThrow();
        var bobThread = store.row(2).orElseThrow();
        assertThat(subscriptions.levelOf(ada.id(), TargetType.THREAD, adaThread.id()))
                .contains(WatchLevel.WATCHING);
        assertThat(subscriptions.levelOf(bob.id(), TargetType.THREAD, bobThread.id()))
                .isEmpty();
    }

    @Test
    void startThread_author_startsAtReadPositionZero() {
        start(ada, "How much do you risk per trade?");

        var id = store.row(1).orElseThrow().id();
        assertThat(readStates.position(ada.id(), id)).isZero();
        assertThat(readStates.position(bob.id(), id)).isNull();
    }

    @Test
    void startThread_scriptInBodyAndTitle_bodyCleanedTitleKeptAsPlainText() {
        threads.startThread(
                ada,
                open.id(),
                "<script>alert(1)</script> title",
                "<p>Hi</p><script>alert(1)</script><img src=x onerror=alert(1)>",
                null);

        var row = store.row(1).orElseThrow();
        assertThat(row.content().bodyHtml()).doesNotContain("script").doesNotContain("onerror");
        assertThat(row.content().title()).isEqualTo("<script>alert(1)</script> title");
        assertThat(row.slug()).isEqualTo("script-alert-1-script-title");
    }

    @Test
    void startThread_invalidTitleOrEmptyBody_isValidationFailedAndWritesNothing() {
        assertCode(() -> start(ada, "too short"), CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> threads.startThread(ada, open.id(), "A long enough title", "<script>x</script>", null),
                CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> threads.startThread(ada, open.id(), "A long enough title", "x".repeat(50_001), null),
                CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.writes).isZero();
    }

    @Test
    void startThread_mutedMember_isMemberMuted() {
        mute(ada);

        assertCode(() -> start(ada, "A thread while muted"), ThreadErrorCode.MEMBER_MUTED);
        assertThat(store.writes).isZero();
    }

    @Test
    void startThread_accountUnknownToTheDirectory_isForbidden() {
        var ghost = new ForumActor(UUID.randomUUID(), false, null);

        assertCode(() -> start(ghost, "A thread by nobody here"), CommonErrorCode.FORBIDDEN);
    }

    @Test
    void startThread_unknownCategory_isCategoryNotFound() {
        assertCode(
                () -> threads.startThread(ada, UUID.randomUUID(), "A long enough title", BODY, null),
                CategoryErrorCode.CATEGORY_NOT_FOUND);
    }

    @Test
    void startThread_staffOnlyCategory_refusesMembersAndAcceptsModerators() {
        assertCode(
                () -> threads.startThread(ada, staffOnly.id(), "An announcement here", BODY, null),
                ThreadErrorCode.CATEGORY_STAFF_ONLY);

        var started = threads.startThread(moderator, staffOnly.id(), "An announcement here", BODY, null);

        assertThat(store.row(started.number()).orElseThrow().categoryId()).isEqualTo(staffOnly.id());
    }

    @Test
    void editThread_authorWithinTheWindow_editsFollowsTheSlugAndRecordsNoAudit() {
        var started = start(ada, "The original title here");
        clock.now = NOW.plus(Duration.ofHours(24));

        var view = threads.editThread(ada, started.number(), 0, "The edited title here", "<p>New body</p>", null);

        assertThat(view.title()).isEqualTo("The edited title here");
        assertThat(view.slug()).isEqualTo("the-edited-title-here");
        assertThat(view.bodyHtml()).isEqualTo("<p>New body</p>");
        assertThat(view.editedAt()).isEqualTo(clock.now);
        assertThat(view.version()).isEqualTo(1);
        assertThat(view.author()).isNotNull();
        assertThat(view.category().slug()).isEqualTo("strategy");
        assertThat(store.row(started.number()).orElseThrow().activity().lastReplyAt())
                .isEqualTo(NOW);
        verify(audit, never()).record(any(), any());
    }

    @Test
    void editThread_authorAfterTheWindow_isEditWindowClosed() {
        var started = start(ada, "The original title here");
        clock.now = NOW.plus(Duration.ofHours(24)).plusSeconds(1);

        assertCode(
                () -> threads.editThread(ada, started.number(), 0, "The edited title here", BODY, null),
                ThreadErrorCode.EDIT_WINDOW_CLOSED);
    }

    @Test
    void editThread_moderatorOnAnotherMembersThreadLater_editsAndRecordsTheAudit() {
        var started = start(ada, "The original title here");
        clock.now = NOW.plus(Duration.ofDays(30));

        threads.editThread(moderator, started.number(), 0, "Edited by a moderator", BODY, null);

        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("forum"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("thread.edited");
        assertThat(entry.getValue().actorLabel()).isEqualTo("mod");
        assertThat(entry.getValue().targetType()).isEqualTo("thread");
        assertThat(entry.getValue().after()).containsEntry("number", started.number());
        assertThat(entry.getValue().before()).isNull();
    }

    @Test
    void editThread_anotherMemberOrUnknownNumber_isThreadNotFound() {
        var started = start(ada, "The original title here");

        assertCode(
                () -> threads.editThread(bob, started.number(), 0, "The edited title here", BODY, null),
                ThreadErrorCode.THREAD_NOT_FOUND);
        assertCode(
                () -> threads.editThread(ada, 999, 0, "The edited title here", BODY, null),
                ThreadErrorCode.THREAD_NOT_FOUND);
    }

    @Test
    void editThread_staleVersionOrLostRace_isConflict() {
        var started = start(ada, "The original title here");

        assertCode(
                () -> threads.editThread(ada, started.number(), 5, "The edited title here", BODY, null),
                CommonErrorCode.CONFLICT);
        store.loseNextUpdate = true;
        assertCode(
                () -> threads.editThread(ada, started.number(), 0, "The edited title here", BODY, null),
                CommonErrorCode.CONFLICT);
    }

    @Test
    void editThread_mutedAuthor_isMemberMuted() {
        var started = start(ada, "The original title here");
        mute(ada);

        assertCode(
                () -> threads.editThread(ada, started.number(), 0, "The edited title here", BODY, null),
                ThreadErrorCode.MEMBER_MUTED);
    }

    // --- Mentions (FRM-05)

    private MentionEvents.MemberMentioned publishedMention() {
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("forum"), eq(MentionEvents.MENTIONED), eq(MentionEvents.VERSION), payload.capture());
        return (MentionEvents.MemberMentioned) payload.getValue();
    }

    @Test
    void startThread_mentions_linksRecordsAndPublishesWithoutTheAuthor() {
        var started = threads.startThread(
                ada, open.id(), "Who else trades the open?", "<p>@bob and @ada and @ghost, see this.</p>", null);

        var row = store.row(started.number()).orElseThrow();
        assertThat(row.content().bodyHtml())
                .contains("<a data-mention=\"\" href=\"/members/bob\"")
                .contains("href=\"/members/ada\"")
                .contains(" @ghost, ");
        assertThat(mentions.of(MentionTarget.THREAD, row.id())).containsExactly(bob.id());
        var event = publishedMention();
        assertThat(event.threadId()).isEqualTo(row.id());
        assertThat(event.replyId()).isNull();
        assertThat(event.replyNumber()).isNull();
        assertThat(event.authorId()).isEqualTo(ada.id());
        assertThat(event.mentionedUserIds()).containsExactly(bob.id());
    }

    @Test
    void startThread_onlySelfMention_publishesNothing() {
        start(ada, "Talking to myself here");
        threads.startThread(ada, open.id(), "Talking to myself again", "<p>@ada remember this</p>", null);

        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void startThread_mentionedMemberMutedTheCategory_isRecordedButNotTold() {
        subscriptions.save(bob.id(), TargetType.CATEGORY, open.id(), WatchLevel.MUTED, NOW);

        var started = threads.startThread(ada, open.id(), "Who else trades the open?", "<p>@bob hi</p>", null);

        assertThat(mentions.of(
                        MentionTarget.THREAD,
                        store.row(started.number()).orElseThrow().id()))
                .containsExactly(bob.id());
        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void editThread_addingAndRemovingMentions_recordsAndTellsOnlyTheNewOne() {
        var carl = member("carl", false);
        var started = threads.startThread(ada, open.id(), "Who else trades the open?", "<p>@bob hi</p>", null);
        var id = store.row(started.number()).orElseThrow().id();
        org.mockito.Mockito.clearInvocations(outbox);

        threads.editThread(ada, started.number(), 0, "Who else trades the open?", "<p>@carl hi</p>", null);

        assertThat(mentions.of(MentionTarget.THREAD, id)).containsExactly(carl.id());
        assertThat(publishedMention().mentionedUserIds()).containsExactly(carl.id());
        org.mockito.Mockito.clearInvocations(outbox);

        threads.editThread(ada, started.number(), 1, "Who else trades the open?", "<p>@carl hello</p>", null);

        verify(outbox, never()).publish(anyString(), anyString(), anyInt(), any());
    }

    @Test
    void editThread_moderatorAddsAMention_isTheAuthorsPostAndExcludesTheAuthor() {
        var started = threads.startThread(ada, open.id(), "Who else trades the open?", "<p>plain</p>", null);
        org.mockito.Mockito.clearInvocations(outbox);

        threads.editThread(moderator, started.number(), 0, "Who else trades the open?", "<p>@ada @mod @bob</p>", null);

        var event = publishedMention();
        assertThat(event.authorId()).isEqualTo(ada.id());
        assertThat(event.mentionedUserIds()).containsExactly(moderator.id(), bob.id());
    }

    // --- Tags (FRM-02)

    private Tag tag(String name) {
        var tag = Tag.create(UUID.randomUUID(), TagName.of(name), NOW);
        tags.put(tag);
        return tag;
    }

    @Test
    void startThread_withTags_attachesThem() {
        var risk = tag("Risk");
        var psychology = tag("Psychology");

        var started = threads.startThread(
                ada, open.id(), "A thread with two tags", BODY, List.of(risk.id(), psychology.id()));

        var id = store.row(started.number()).orElseThrow().id();
        assertThat(tags.threadTags.get(id)).containsExactly(risk.id(), psychology.id());
    }

    @Test
    void startThread_fourRepeatedOrUnknownTags_isValidationFailedAndSavesNoThread() {
        var a = tag("Alpha");
        var b = tag("Bravo");
        var c = tag("Charlie");
        var d = tag("Delta");

        assertCode(
                () -> threads.startThread(
                        ada, open.id(), "A thread with four tags", BODY, List.of(a.id(), b.id(), c.id(), d.id())),
                CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> threads.startThread(ada, open.id(), "A thread with a repeat", BODY, List.of(a.id(), a.id())),
                CommonErrorCode.VALIDATION_FAILED);
        assertCode(
                () -> threads.startThread(
                        ada, open.id(), "A thread with an unknown tag", BODY, List.of(a.id(), UUID.randomUUID())),
                CommonErrorCode.VALIDATION_FAILED);
        assertThat(store.writes).isZero();
        assertThat(tags.threadTags).isEmpty();
    }

    @Test
    void editThread_tagIdsReplaceTheSet_absentKeepsIt_emptyClearsIt() {
        var a = tag("Alpha");
        var b = tag("Bravo");
        var started = threads.startThread(ada, open.id(), "A thread to retag here", BODY, List.of(a.id()));
        var id = store.row(started.number()).orElseThrow().id();

        var replaced = threads.editThread(ada, started.number(), 0, "A thread to retag here", BODY, List.of(b.id()));
        assertThat(replaced.tags()).containsExactly(new ThreadTag("bravo", "Bravo"));
        var kept = threads.editThread(ada, started.number(), 1, "A thread to retag there", BODY, null);
        assertThat(kept.tags()).containsExactly(new ThreadTag("bravo", "Bravo"));
        threads.editThread(ada, started.number(), 2, "A thread to retag there", BODY, List.of());
        assertThat(tags.threadTags.get(id)).isEmpty();
    }

    @Test
    void editThread_tagsOnAnotherMembersThreadOrAfterTheWindow_areRefused() {
        var a = tag("Alpha");
        var started = start(ada, "The original title here");

        assertCode(
                () -> threads.editThread(bob, started.number(), 0, "The edited title here", BODY, List.of(a.id())),
                ThreadErrorCode.THREAD_NOT_FOUND);
        clock.now = NOW.plus(Duration.ofDays(2));
        assertCode(
                () -> threads.editThread(ada, started.number(), 0, "The edited title here", BODY, List.of(a.id())),
                ThreadErrorCode.EDIT_WINDOW_CLOSED);
        assertThat(tags.threadTags).isEmpty();
    }
}
