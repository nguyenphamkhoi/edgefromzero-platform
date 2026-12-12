package com.edgefromzero.journal.weeklyreview.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.weeklyreview.domain.IsoWeek;
import com.edgefromzero.journal.weeklyreview.domain.ReviewNotes;
import com.edgefromzero.journal.weeklyreview.domain.WeeklyReview;
import com.edgefromzero.journal.weeklyreview.domain.WeeklyReviewCompletedException;
import com.edgefromzero.journal.weeklyreview.domain.WeeklyReviewRejectedException;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-11: a Member reads and writes their Weekly reviews ({@code JOURNAL_USE}). Every method reads or writes only the
 * caller's rows: another Member's review answers {@code 404 WEEKLY_REVIEW_NOT_FOUND}, as a missing one does, whatever
 * the caller's roles. A review created by hand sends no reminder. Not audited (decision 30).
 */
@Service
public class WeeklyReviews {

    public static final int MAX_SIZE = 100;

    private final WeeklyReviewStore store;
    private final WeeklyReviewCreation creation;
    private final MemberTimeZones zones;
    private final Clock clock;

    public WeeklyReviews(WeeklyReviewStore store, WeeklyReviewCreation creation, MemberTimeZones zones, Clock clock) {
        this.store = store;
        this.creation = creation;
        this.zones = zones;
        this.clock = clock;
    }

    /** The caller's reviews, newest week first. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public WeeklyReviewPage listMyWeeklyReviews(UUID member, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        return new WeeklyReviewPage(store.pageOf(member, page, size), page, size, store.count(member));
    }

    /** The caller's review of {@code isoWeek} ({@code yyyy-Www}); a malformed week is {@code 400}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public WeeklyReviewView getMyWeeklyReview(UUID member, String isoWeek) {
        return view(owned(member, week(isoWeek)));
    }

    /**
     * The caller's review of an ended week, created by hand with its snapshot (no reminder). A week not yet ended in
     * the caller's time zone is {@code 400 VALIDATION_FAILED}; an existing review {@code 409 WEEKLY_REVIEW_EXISTS}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public WeeklyReviewView createWeeklyReview(UUID member, String isoWeek) {
        var week = week(isoWeek);
        var zone = zoneOf(member);
        var now = clock.instant();
        if (!week.endedAt(now, zone)) {
            throw invalid("The week " + week + " has not ended yet in your time zone.");
        }
        if (store.exists(member, week)) {
            throw exists(week);
        }
        var from = week.start(zone);
        var to = week.end(zone);
        var review = WeeklyReview.create(
                Ids.newId(), member, week, from, to, creation.snapshotOf(member, from, to, zone), now);
        if (!store.insert(review, member.toString())) {
            throw exists(week);
        }
        return view(review);
    }

    /**
     * Replaces the notes, the focus for the next week and the completion when {@code version} is the stored one (else
     * {@code 409 CONFLICT}). An edit that changes nothing writes nothing.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public WeeklyReviewView updateWeeklyReview(
            UUID member, String isoWeek, String notes, String focusNextWeek, boolean completed, long version) {
        var week = week(isoWeek);
        ReviewNotes next;
        try {
            next = ReviewNotes.of(notes, focusNextWeek);
        } catch (WeeklyReviewRejectedException rejected) {
            throw invalid(rejected.getMessage());
        }
        var review = owned(member, week);
        if (review.version() != version) {
            throw versionConflict();
        }
        if (review.edit(next, completed, clock.instant())) {
            save(review, version, member);
        }
        return view(review);
    }

    /**
     * Takes the snapshot of the review's week again (its stored bounds) while it is open: a completed review is
     * {@code 409 WEEKLY_REVIEW_COMPLETED}, another {@code version} than the stored one {@code 409 CONFLICT}.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public WeeklyReviewView recomputeWeeklyReview(UUID member, String isoWeek, long version) {
        var review = owned(member, week(isoWeek));
        if (review.completed()) {
            throw completed();
        }
        if (review.version() != version) {
            throw versionConflict();
        }
        var snapshot = creation.snapshotOf(member, review.weekStart(), review.weekEnd(), zoneOf(member));
        try {
            review.recompute(snapshot, clock.instant());
        } catch (WeeklyReviewCompletedException e) {
            throw completed();
        }
        save(review, version, member);
        return view(review);
    }

    private void save(WeeklyReview review, long version, UUID member) {
        if (!store.update(review, version, member.toString())) {
            throw versionConflict();
        }
        review.stored();
    }

    private WeeklyReviewView view(WeeklyReview review) {
        Set<UUID> ids = new HashSet<>();
        var snapshot = review.snapshot();
        if (snapshot.bestTradeId() != null) {
            ids.add(snapshot.bestTradeId());
        }
        if (snapshot.worstTradeId() != null) {
            ids.add(snapshot.worstTradeId());
        }
        return new WeeklyReviewView(review, ids.isEmpty() ? Map.of() : store.tradeLinks(review.userId(), ids));
    }

    private WeeklyReview owned(UUID member, IsoWeek week) {
        return store.findOwned(member, week)
                .orElseThrow(() -> new BusinessException(
                        WeeklyReviewErrorCode.WEEKLY_REVIEW_NOT_FOUND, "Weekly review not found."));
    }

    private ZoneId zoneOf(UUID member) {
        return zones.of(Set.of(member)).getOrDefault(member, ZoneOffset.UTC);
    }

    private static IsoWeek week(String isoWeek) {
        return IsoWeek.parse(Objects.requireNonNullElse(isoWeek, "").strip())
                .orElseThrow(() -> invalid("isoWeek must be an ISO week such as 2026-W50."));
    }

    private static BusinessException exists(IsoWeek week) {
        return new BusinessException(
                WeeklyReviewErrorCode.WEEKLY_REVIEW_EXISTS, "You already have a weekly review for " + week + ".");
    }

    private static BusinessException completed() {
        return new BusinessException(
                WeeklyReviewErrorCode.WEEKLY_REVIEW_COMPLETED,
                "This weekly review is completed and keeps its figures; reopen it to recompute.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The weekly review changed since you opened it; reload it and try again.");
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
