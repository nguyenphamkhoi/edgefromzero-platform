package com.edgefromzero.journal.review.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.ErrorCode;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.journal.mistake.FakeMistakeStore;
import com.edgefromzero.journal.mistake.application.MistakeDefaults;
import com.edgefromzero.journal.mistake.application.MistakeErrorCode;
import com.edgefromzero.journal.mistake.application.MyMistakes;
import com.edgefromzero.journal.mistake.application.TradeMistakeItem;
import com.edgefromzero.journal.mistake.application.TradeMistakeView;
import com.edgefromzero.journal.mistake.application.TradeMistakes;
import com.edgefromzero.journal.plan.domain.Emotion;
import com.edgefromzero.journal.review.FakeTradeReviewStore;
import com.edgefromzero.journal.review.domain.PlanFollowed;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TradeReviewsTest {

    /** The content facade, faked: the Published Posts are the ones a test adds; it counts its calls. */
    static class FakePosts implements PostDirectory {
        final Map<UUID, PublishedPost> published = new HashMap<>();
        final List<Collection<UUID>> asked = new ArrayList<>();

        UUID publish(String slug, String title) {
            var id = UUID.randomUUID();
            published.put(
                    id,
                    new PublishedPost(
                            id,
                            slug,
                            title,
                            "An excerpt",
                            "article",
                            null,
                            null,
                            null,
                            null,
                            Instant.parse("2026-12-01T00:00:00Z"),
                            null));
            return id;
        }

        @Override
        public Map<UUID, PublishedPost> findPublishedByIds(Collection<UUID> ids) {
            asked.add(List.copyOf(ids));
            var found = new HashMap<UUID, PublishedPost>();
            ids.stream().filter(published::containsKey).forEach(id -> found.put(id, published.get(id)));
            return found;
        }

        @Override
        public Optional<PublishedPost> findPublishedBySlug(String slug) {
            return Optional.empty();
        }

        @Override
        public Optional<String> resolveRedirect(String path) {
            return Optional.empty();
        }

        @Override
        public PublishedInPeriod findPublishedBetween(Instant from, Instant to, int limit) {
            return new PublishedInPeriod(List.of(), 0);
        }
    }

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-10T09:00:00Z"));
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };
    private final FakeMistakeStore mistakeStore = new FakeMistakeStore();
    private final MyMistakes myMistakes = new MyMistakes(mistakeStore, new MistakeDefaults(mistakeStore), clock);
    private final FakeTradeReviewStore store = new FakeTradeReviewStore();
    private final FakePosts posts = new FakePosts();
    private final TradeReviews reviews =
            new TradeReviews(store, new TradeMistakes(mistakeStore, mistakeStore, clock), posts, clock);
    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID trade = UUID.randomUUID();

    @BeforeEach
    void closedTrade() {
        store.addTrade(ada, trade, TradeStatus.CLOSED);
        mistakeStore.addTrade(ada, trade);
    }

    private static void fails(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(code));
    }

    private static ReviewCommand command(List<TradeMistakeItem> mistakes, UUID lessonPostId) {
        return new ReviewCommand(
                "PARTLY",
                mistakes,
                List.of("CALM", "FRUSTRATED"),
                3,
                "  Waited for the close ",
                "Size down",
                lessonPostId);
    }

    @Test
    void getTradeReview_withoutReview_isEmpty_andShowsTheTradesMistakes() {
        var view = reviews.getTradeReview(ada, trade);

        assertThat(view.planFollowed()).isNull();
        assertThat(view.reviewedAt()).isNull();
        assertThat(view.emotionsAfter()).isEmpty();
        assertThat(view.mistakes()).isEmpty();
        assertThat(view.lessonPost()).isNull();
        assertThat(view.lessonPostUnavailable()).isFalse();
        assertThat(posts.asked).isEmpty();
    }

    @Test
    void saveTradeReview_storesEveryField_withTheMistakesAndTheLessonPost() {
        var moved =
                myMistakes.createMistake(ada, "EXECUTION", "Moved stop-loss").id();
        var post = posts.publish("risk-first", "Risk first");

        var saved = reviews.saveTradeReview(ada, trade, command(List.of(new TradeMistakeItem(moved, "0.5")), post));

        assertThat(saved.planFollowed()).isEqualTo(PlanFollowed.PARTLY);
        assertThat(saved.emotionsAfter()).containsExactly(Emotion.CALM, Emotion.FRUSTRATED);
        assertThat(saved.emotionAfterIntensity()).isEqualTo(3);
        assertThat(saved.wentWell()).isEqualTo("Waited for the close");
        assertThat(saved.lesson()).isEqualTo("Size down");
        assertThat(saved.mistakes()).extracting(TradeMistakeView::costR).containsExactly("0.5");
        assertThat(saved.lessonPost()).isEqualTo(new TradeReviewView.LessonPostView(post, "risk-first", "Risk first"));
        assertThat(saved.lessonPostUnavailable()).isFalse();
        assertThat(saved.reviewedAt()).isEqualTo(now.get());
        assertThat(reviews.getTradeReview(ada, trade)).isEqualTo(saved);
        assertThat(mistakeStore.has(trade, moved)).isTrue();
    }

    @Test
    void saveTradeReview_secondSave_replacesTheFields_andKeepsTheFirstReviewTime() {
        var first = reviews.saveTradeReview(ada, trade, command(List.of(), null));
        now.set(Instant.parse("2026-12-11T10:00:00Z"));

        var second = reviews.saveTradeReview(
                ada, trade, new ReviewCommand("NO", List.of(), List.of(), null, null, null, null));

        assertThat(second.planFollowed()).isEqualTo(PlanFollowed.NO);
        assertThat(second.wentWell()).isNull();
        assertThat(second.emotionsAfter()).isEmpty();
        assertThat(second.reviewedAt()).isEqualTo(first.reviewedAt());
        assertThat(store.rows.get(trade).updatedAt()).isEqualTo(Instant.parse("2026-12-11T10:00:00Z"));
    }

    @Test
    void saveTradeReview_tradeNotClosed_isRefused() {
        var open = UUID.randomUUID();
        store.addTrade(ada, open, TradeStatus.OPEN);

        fails(() -> reviews.saveTradeReview(ada, open, command(List.of(), null)), ReviewErrorCode.TRADE_NOT_CLOSED);
        assertThat(store.rows).doesNotContainKey(open);
    }

    @Test
    void saveTradeReview_anotherMembersTrade_isNotFound() {
        fails(() -> reviews.saveTradeReview(bob, trade, command(List.of(), null)), TradeErrorCode.TRADE_NOT_FOUND);
        fails(() -> reviews.getTradeReview(bob, trade), TradeErrorCode.TRADE_NOT_FOUND);
    }

    @Test
    void saveTradeReview_brokenField_isAValidationError_beforeTheTradeIsLookedAt() {
        var unknown = UUID.randomUUID();
        fails(
                () -> reviews.saveTradeReview(
                        bob, unknown, new ReviewCommand(null, List.of(), List.of(), null, null, null, null)),
                CommonErrorCode.VALIDATION_FAILED);
        fails(
                () -> reviews.saveTradeReview(
                        ada, trade, new ReviewCommand("YES", List.of(), List.of("CALM"), null, null, null, null)),
                CommonErrorCode.VALIDATION_FAILED);
        fails(
                () -> reviews.saveTradeReview(
                        ada, trade, new ReviewCommand("YES", List.of(), List.of(), 2, null, null, null)),
                CommonErrorCode.VALIDATION_FAILED);
        fails(
                () -> reviews.saveTradeReview(
                        ada, trade, new ReviewCommand("YES", List.of(), List.of(), null, "x".repeat(2001), null, null)),
                CommonErrorCode.VALIDATION_FAILED);
        var twentyOne = IntStream.range(0, 21)
                .mapToObj(i -> new TradeMistakeItem(UUID.randomUUID(), null))
                .toList();
        fails(() -> reviews.saveTradeReview(bob, unknown, command(twentyOne, null)), CommonErrorCode.VALIDATION_FAILED);
        fails(
                () -> reviews.saveTradeReview(
                        bob, unknown, command(List.of(new TradeMistakeItem(UUID.randomUUID(), "100.5")), null)),
                CommonErrorCode.VALIDATION_FAILED);
    }

    @Test
    void saveTradeReview_unpublishedOrUnknownLessonPost_isNotFound() {
        fails(
                () -> reviews.saveTradeReview(ada, trade, command(List.of(), UUID.randomUUID())),
                ReviewErrorCode.LESSON_POST_NOT_FOUND);
        assertThat(store.rows).doesNotContainKey(trade);
    }

    @Test
    void saveTradeReview_retiredMistakeNotOnTheTrade_isRefused_andNothingIsStored() {
        var old = myMistakes.createMistake(ada, "PLAN", "Old habit").id();
        myMistakes.updateMistake(ada, old, "PLAN", "Old habit", true);

        fails(
                () -> reviews.saveTradeReview(ada, trade, command(List.of(new TradeMistakeItem(old, "1")), null)),
                MistakeErrorCode.MISTAKE_RETIRED);
        assertThat(store.rows).doesNotContainKey(trade);
    }

    @Test
    void lessonPost_noLongerPublished_isShownUnavailable_andKeptOnTheNextSave() {
        var post = posts.publish("old-lesson", "Old lesson");
        reviews.saveTradeReview(ada, trade, command(List.of(), post));
        posts.published.remove(post);

        var read = reviews.getTradeReview(ada, trade);
        var saved = reviews.saveTradeReview(ada, trade, command(List.of(), post));

        assertThat(read.lessonPost()).isNull();
        assertThat(read.lessonPostUnavailable()).isTrue();
        assertThat(read.lessonPostId()).isEqualTo(post);
        assertThat(saved.lessonPostUnavailable()).isTrue();
        assertThat(store.rows.get(trade).details().lessonPostId()).isEqualTo(post);
        assertThat(posts.asked).allSatisfy(ids -> assertThat(ids).containsExactly(post));
    }

    @Test
    void reviewedTrades_andExportAndErasure_seeOnlyTheOwnersReviews() {
        reviews.saveTradeReview(ada, trade, command(List.of(), null));
        var other = UUID.randomUUID();

        assertThat(new ReviewedTrades(store).withNotes(ada, List.of(trade, other)))
                .containsExactly(trade);
        assertThat(new ReviewedTrades(store).withNotes(ada, List.of())).isEmpty();
        assertThat(new ReviewedTrades(store).withNotes(bob, List.of(trade))).isEmpty();
        assertThat(new TradeReviewExport(store).reviewsOf(ada)).singleElement().satisfies(e -> {
            assertThat(e.tradeId()).isEqualTo(trade);
            assertThat(e.planFollowed()).isEqualTo(PlanFollowed.PARTLY);
            assertThat(e.reviewedAt()).isEqualTo(now.get());
        });
        assertThat(new TradeReviewErasure(store).eraseOf(bob)).isZero();
        assertThat(new TradeReviewErasure(store).eraseOf(ada)).isEqualTo(1);
        assertThat(new TradeReviewExport(store).reviewsOf(ada)).isEmpty();
    }
}
