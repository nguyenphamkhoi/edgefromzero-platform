package com.edgefromzero.journal.rule;

import com.edgefromzero.journal.rule.application.ExportedRuleAlert;
import com.edgefromzero.journal.rule.application.RuleAlertStore;
import com.edgefromzero.journal.rule.application.RuleAlertSummary;
import com.edgefromzero.journal.rule.application.RuleAlertView;
import com.edgefromzero.journal.rule.domain.Rule;
import com.edgefromzero.journal.rule.domain.RuleCheck;
import com.edgefromzero.journal.trade.application.TradeFilter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * An in-memory {@link RuleAlertStore}: the other Trades the check reads are set by the test ({@link #others}, all
 * returned whatever the window, which the domain filters); the alerts are kept as export rows. The list and summary
 * answer only what the test put in {@link #views} and {@link #summaries}.
 */
public class FakeRuleAlertStore implements RuleAlertStore {

    public final List<RuleCheck.OtherTrade> others = new ArrayList<>();
    public final List<RuleCheck.Window> windows = new ArrayList<>();
    public final List<Row> rows = new ArrayList<>();
    public final List<RuleAlertView> views = new ArrayList<>();
    public final List<RuleAlertSummary> summaries = new ArrayList<>();

    /** One written alert with its owner. */
    public record Row(UUID id, UUID userId, UUID tradeId, Rule rule, int limit, Instant createdAt) {}

    @Override
    public List<RuleCheck.OtherTrade> othersAround(
            UUID userId, UUID tradeId, Instant openedAt, RuleCheck.Window window) {
        windows.add(window);
        return List.copyOf(others);
    }

    @Override
    public boolean insert(UUID id, UUID userId, UUID tradeId, Rule rule, int limit, Instant createdAt) {
        if (rows.stream().anyMatch(row -> row.tradeId().equals(tradeId) && row.rule() == rule)) {
            return false;
        }
        rows.add(new Row(id, userId, tradeId, rule, limit, createdAt));
        return true;
    }

    @Override
    public List<RuleAlertView> page(UUID userId, TradeFilter filter, Rule rule, int page, int size) {
        return views.stream()
                .filter(view -> rule == null || view.rule() == rule)
                .skip((long) page * size)
                .limit(size)
                .toList();
    }

    @Override
    public long count(UUID userId, TradeFilter filter, Rule rule) {
        return views.stream()
                .filter(view -> rule == null || view.rule() == rule)
                .count();
    }

    @Override
    public List<RuleAlertSummary> summary(UUID userId, TradeFilter filter) {
        return List.copyOf(summaries);
    }

    @Override
    public List<ExportedRuleAlert> findAllOf(UUID userId) {
        return rows.stream()
                .filter(row -> row.userId().equals(userId))
                .sorted(Comparator.comparing(Row::createdAt).reversed())
                .map(row -> new ExportedRuleAlert(row.id(), row.tradeId(), row.rule(), row.limit(), row.createdAt()))
                .toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var before = rows.size();
        rows.removeIf(row -> row.userId().equals(userId));
        return before - rows.size();
    }
}
