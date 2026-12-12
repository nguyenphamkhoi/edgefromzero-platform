package com.edgefromzero.journal.analytics.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.identity.facade.MemberTimeZones;
import com.edgefromzero.journal.analytics.domain.TradeStatistics;
import com.edgefromzero.journal.trade.application.TradeFilter;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-10: the Analytics of the Closed trades among those of JRN-02's {@link TradeFilter} (decision 23), computed by
 * {@link TradeStatistics} from one projection query. Weekdays and hours are in the Member's time zone ({@code
 * identity.facade.MemberTimeZones}, decision 12). Reads only the owner's rows, whatever the caller's roles. Not audited.
 */
@Service
public class TradeAnalytics {

    /** The most Closed trades one computation reads. */
    public static final int MAX_TRADES = 20_000;

    private final AnalyticsQuery query;
    private final MemberTimeZones zones;

    public TradeAnalytics(AnalyticsQuery query, MemberTimeZones zones) {
        this.query = query;
        this.zones = zones;
    }

    /** The signed-in Member's Analytics ({@code JOURNAL_USE}), weekdays and hours in the zone of their profile. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public TradeStatistics getMyAnalytics(UUID member, TradeFilter filter) {
        var zone = zones.of(Set.of(member)).getOrDefault(member, ZoneOffset.UTC);
        return statisticsOf(member, filter, zone);
    }

    /**
     * The Analytics of {@code owner}'s Closed trades of {@code filter}, weekdays and hours in {@code zone}: the one
     * computation, also for JRN-11's weekly review (a job, so no authority check here; the caller names the owner). More
     * than {@value #MAX_TRADES} Trades is {@code 400 ANALYTICS_TOO_MANY_TRADES}.
     */
    @Transactional(readOnly = true)
    public TradeStatistics statisticsOf(UUID owner, TradeFilter filter, ZoneId zone) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(filter, "filter");
        var trades = query.closedTrades(owner, filter, MAX_TRADES + 1);
        if (trades.size() > MAX_TRADES) {
            throw new BusinessException(
                    AnalyticsErrorCode.ANALYTICS_TOO_MANY_TRADES,
                    "The filter matches more than " + MAX_TRADES + " closed trades. Narrow it down, for example by"
                            + " dates or account.");
        }
        return TradeStatistics.of(trades, zone);
    }
}
