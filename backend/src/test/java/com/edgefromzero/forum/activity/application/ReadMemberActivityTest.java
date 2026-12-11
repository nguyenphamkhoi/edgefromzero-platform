package com.edgefromzero.forum.activity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.activity.FakeActivityStore;
import com.edgefromzero.forum.activity.domain.ActivityList;
import com.edgefromzero.forum.category.FakeMemberDirectory;
import com.edgefromzero.forum.reaction.application.ReactionCounts;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReadMemberActivityTest {

    private static final Instant AT = Instant.parse("2026-12-11T10:00:00Z");

    private FakeMemberDirectory members;
    private FakeActivityStore store;
    private ReadMemberActivity read;
    private UUID ada;

    @BeforeEach
    void setUp() {
        members = new FakeMemberDirectory();
        store = new FakeActivityStore();
        read = new ReadMemberActivity(members, store);
        ada = UUID.randomUUID();
        members.add(ada, "ada_trader");
    }

    private static ActivityItem item(long threadNumber, Integer replyNumber) {
        return new ActivityItem(
                replyNumber == null ? ReactionTarget.THREAD : ReactionTarget.REPLY,
                threadNumber,
                "a-thread",
                "A thread title",
                replyNumber,
                "Some text",
                AT,
                0);
    }

    private static void assertError(ThrowingCallable call, CommonErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
    }

    @Test
    void getMemberForumSummary_countsOfTheMember_answersTotalsAndEachKind() {
        store.putCounts(
                ada, new ActivityStore.PostCounts(3, 7, 2, Map.of(ReactionKind.HEART, 4L, ReactionKind.BULB, 1L)));

        var summary = read.getMemberForumSummary("ada_trader");

        assertThat(summary.threads()).isEqualTo(3);
        assertThat(summary.replies()).isEqualTo(7);
        assertThat(summary.acceptedAnswers()).isEqualTo(2);
        assertThat(summary.reactionsReceived().total()).isEqualTo(5);
        assertThat(summary.reactionsReceived().byKind()).isEqualTo(new ReactionCounts(0, 4, 0, 1, 0));
        assertThat(store.countCalls).containsExactly(Set.of(ada));
    }

    @Test
    void getMemberForumSummary_memberWithoutPosts_answersZeros() {
        var summary = read.getMemberForumSummary("ada_trader");

        assertThat(summary.threads()).isZero();
        assertThat(summary.replies()).isZero();
        assertThat(summary.acceptedAnswers()).isZero();
        assertThat(summary.reactionsReceived().total()).isZero();
        assertThat(summary.reactionsReceived().byKind()).isEqualTo(new ReactionCounts(0, 0, 0, 0, 0));
    }

    @Test
    void getMemberForumSummary_handleInUpperCase_isMatchedInLowerCase() {
        read.getMemberForumSummary("Ada_Trader");

        assertThat(members.lastHandles).containsExactly("ada_trader");
    }

    @Test
    void getMemberForumSummary_bannedOrMutedMember_isShown() {
        var bob = UUID.randomUUID();
        members.put(new MemberDirectory.Member(bob, "bob_muted", "Bob", null, 0, Set.of("MEMBER"), AT));
        store.putCounts(bob, new ActivityStore.PostCounts(1, 0, 0, Map.of()));

        assertThat(read.getMemberForumSummary("bob_muted").threads()).isEqualTo(1);
    }

    @Test
    void getMemberForumSummary_unknownHandle_isNotFound() {
        assertError(() -> read.getMemberForumSummary("nobody_here"), CommonErrorCode.NOT_FOUND);
    }

    @Test
    void getMemberForumSummary_handleOfAnotherShape_isNotFoundWithoutALookup() {
        assertError(() -> read.getMemberForumSummary("a"), CommonErrorCode.NOT_FOUND);
        assertError(() -> read.getMemberForumSummary("ada-trader"), CommonErrorCode.NOT_FOUND);
        assertThat(members.handleCalls).isZero();
    }

    @Test
    void listMemberForumActivity_secondPage_answersItsItemsAndTheTotal() {
        store.add(ada, ActivityList.REPLIES, item(1, 1));
        store.add(ada, ActivityList.REPLIES, item(2, 4));
        store.add(ada, ActivityList.REPLIES, item(3, 2));
        store.add(ada, ActivityList.THREADS, item(9, null));

        var page = read.listMemberForumActivity("ada_trader", "REPLIES", 1, 2);

        assertThat(page.items()).extracting(ActivityItem::threadNumber).containsExactly(3L);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(2);
        assertThat(page.total()).isEqualTo(3);
    }

    @Test
    void listMemberForumActivity_emptyList_answersNoItems() {
        var page = read.listMemberForumActivity("ada_trader", "ACCEPTED", 0, 20);

        assertThat(page.items()).isEmpty();
        assertThat(page.total()).isZero();
    }

    @Test
    void listMemberForumActivity_unknownKindOrOutOfRangePaging_isRefused() {
        assertError(
                () -> read.listMemberForumActivity("ada_trader", "LIKES", 0, 20), CommonErrorCode.VALIDATION_FAILED);
        assertError(
                () -> read.listMemberForumActivity("ada_trader", "threads", 0, 20), CommonErrorCode.VALIDATION_FAILED);
        assertError(
                () -> read.listMemberForumActivity("ada_trader", "THREADS", -1, 20), CommonErrorCode.VALIDATION_FAILED);
        assertError(
                () -> read.listMemberForumActivity("ada_trader", "THREADS", 0, 0), CommonErrorCode.VALIDATION_FAILED);
        assertError(
                () -> read.listMemberForumActivity("ada_trader", "THREADS", 0, 51), CommonErrorCode.VALIDATION_FAILED);
        assertThat(read.listMemberForumActivity("ada_trader", "THREADS", 0, 50).size())
                .isEqualTo(50);
    }

    @Test
    void listMemberForumActivity_unknownHandle_isNotFound() {
        assertError(() -> read.listMemberForumActivity("nobody_here", "THREADS", 0, 20), CommonErrorCode.NOT_FOUND);
    }
}
