package com.edgefromzero.journal.review.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.journal.mistake.application.TradeMistakeView;
import com.edgefromzero.journal.mistake.application.TradeMistakes;
import com.edgefromzero.journal.review.application.TradeReviewView.LessonPostView;
import com.edgefromzero.journal.review.domain.TradeReview;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-08: a Member reviews a Trade after it closed ({@code JOURNAL_USE}): plan followed, the Mistakes with their cost
 * (written by JRN-09's {@link TradeMistakes#replace} in this transaction), the emotions after, what went well, the
 * lesson and a lesson Post. One Review per Trade, replaced as a whole, only for a {@code CLOSED} Trade
 * ({@code 409 TRADE_NOT_CLOSED}). Another member's Trade answers {@code 404 TRADE_NOT_FOUND}, whatever the caller's
 * roles (ADR 0024). The lesson Post is read only through {@code content.facade.PostDirectory}, one call per request;
 * only its id leaves the module (B7). Not audited, no event.
 */
@Service
public class TradeReviews {

    private final TradeReviewStore reviews;
    private final TradeMistakes mistakes;
    private final PostDirectory posts;
    private final Clock clock;

    public TradeReviews(TradeReviewStore reviews, TradeMistakes mistakes, PostDirectory posts, Clock clock) {
        this.reviews = reviews;
        this.mistakes = mistakes;
        this.posts = posts;
        this.clock = clock;
    }

    /** The Review of the caller's Trade, in any status; empty fields and {@code reviewedAt} null when none. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public TradeReviewView getTradeReview(UUID member, UUID tradeId) {
        reviews.findTradeStatus(member, tradeId).orElseThrow(TradeReviews::tradeNotFound);
        var marked = mistakes.listTradeMistakes(member, tradeId);
        return reviews.find(member, tradeId)
                .map(review -> view(review, marked))
                .orElseGet(() -> TradeReviewView.empty(marked));
    }

    /**
     * Replaces the Review of the caller's closed Trade as a whole. The order of the refusals: the request's fields
     * ({@code 400}), the Trade ({@code 404}), its status ({@code 409 TRADE_NOT_CLOSED}), the lesson Post, then the
     * Mistakes (JRN-09's rules). A lesson Post newly chosen must be Published ({@code 404 LESSON_POST_NOT_FOUND}); the
     * one already stored stays even when it is no longer published, as a retired Mistake stays on its Trade.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradeReviewView saveTradeReview(UUID member, UUID tradeId, ReviewCommand command) {
        var details = command.details();
        var status = reviews.lockTrade(member, tradeId).orElseThrow(TradeReviews::tradeNotFound);
        if (status != TradeStatus.CLOSED) {
            throw new BusinessException(ReviewErrorCode.TRADE_NOT_CLOSED, "Only a closed trade can be reviewed.");
        }
        var stored = reviews.find(member, tradeId).orElse(null);
        var postId = details.lessonPostId();
        var post = lessonPost(postId);
        var kept = stored != null && Objects.equals(postId, stored.details().lessonPostId());
        if (postId != null && post == null && !kept) {
            throw new BusinessException(
                    ReviewErrorCode.LESSON_POST_NOT_FOUND, "The lesson post is not a published post.");
        }
        var marked = mistakes.replace(member, tradeId, command.mistakes());
        // PostgreSQL keeps microseconds: the answer shows the review time as a later read will.
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var review = TradeReview.written(tradeId, member, details, stored, now);
        reviews.save(review);
        return TradeReviewView.of(review, marked, post);
    }

    private TradeReviewView view(TradeReview review, List<TradeMistakeView> marked) {
        return TradeReviewView.of(review, marked, lessonPost(review.details().lessonPostId()));
    }

    /** The Published Post with this id, in one facade call; null when there is none (or no id). */
    private LessonPostView lessonPost(UUID postId) {
        if (postId == null) {
            return null;
        }
        var post = posts.findPublishedByIds(Set.of(postId)).get(postId);
        return post == null ? null : new LessonPostView(post.id(), post.slug(), post.title());
    }

    private static BusinessException tradeNotFound() {
        return new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found.");
    }
}
