package com.edgefromzero.journal.trade.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.trade.domain.Tags;
import com.edgefromzero.journal.trade.domain.TradeRejectedException;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The one filter of the Trade list, analytics, the CSV export, the rule alerts and the weekly review (Phase 3 plan,
 * decision 11). Every part is optional: {@code accountIds} (empty: every account; several allowed), the Instrument, the
 * Setup, the status, one Tag, and {@code from} (inclusive) / {@code to} (exclusive), instants the SPA computes from
 * calendar days in the profile's time zone, applied to the entry time ({@code opened_at}, a planned Trade's
 * {@code created_at}). An id of another member matches nothing: the owner is always part of the query
 * ({@code TradeFilterSql}). {@code toReview} (JRN-08, decision 22) keeps the {@code CLOSED} Trades without a Review and
 * orders them oldest close first; only the Trade list sets it.
 */
public record TradeFilter(
        Set<UUID> accountIds,
        UUID instrumentId,
        UUID setupId,
        TradeStatus status,
        String tag,
        Instant from,
        Instant to,
        boolean toReview) {

    public static final int MAX_ACCOUNTS = 50;

    /** Every Trade of the owner. */
    public static final TradeFilter ALL = new TradeFilter(Set.of(), null, null, null, null, null, null);

    public TradeFilter {
        accountIds = accountIds == null ? Set.of() : Set.copyOf(accountIds);
    }

    /** The filter of decision 11 without {@code toReview}. */
    public TradeFilter(
            Set<UUID> accountIds,
            UUID instrumentId,
            UUID setupId,
            TradeStatus status,
            String tag,
            Instant from,
            Instant to) {
        this(accountIds, instrumentId, setupId, status, tag, from, to, false);
    }

    /** The same filter keeping only the Trades "to review" (JRN-08). */
    public TradeFilter toReviewOnly() {
        return new TradeFilter(accountIds, instrumentId, setupId, status, tag, from, to, true);
    }

    /**
     * The filter of the request parameters; an unknown status, a malformed tag or instant, more than
     * {@value #MAX_ACCOUNTS} accounts or {@code from} after {@code to} is {@code 400 VALIDATION_FAILED}.
     */
    public static TradeFilter of(
            List<UUID> accountIds, UUID instrumentId, UUID setupId, String status, String tag, String from, String to) {
        var accounts = new LinkedHashSet<UUID>();
        if (accountIds != null) {
            accountIds.stream().filter(java.util.Objects::nonNull).forEach(accounts::add);
        }
        if (accounts.size() > MAX_ACCOUNTS) {
            throw invalid("At most " + MAX_ACCOUNTS + " accounts can be chosen at once.");
        }
        var fromInstant = instant("from", from);
        var toInstant = instant("to", to);
        if (fromInstant != null && toInstant != null && fromInstant.isAfter(toInstant)) {
            throw invalid("from must not be after to.");
        }
        return new TradeFilter(accounts, instrumentId, setupId, status(status), tag(tag), fromInstant, toInstant);
    }

    private static TradeStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        for (var status : TradeStatus.values()) {
            if (status.name().equals(value)) {
                return status;
            }
        }
        throw invalid("status must be PLANNED, OPEN, CLOSED or CANCELLED.");
    }

    private static String tag(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Tags.tag(value);
        } catch (TradeRejectedException rejected) {
            throw invalid(rejected.getMessage());
        }
    }

    private static Instant instant(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw invalid(field + " must be an ISO-8601 instant such as 2026-12-01T00:00:00Z.");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
