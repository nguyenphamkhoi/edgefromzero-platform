package com.edgefromzero.journal.rule.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.rule.domain.Rule;
import com.edgefromzero.journal.trade.application.TradeFilter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-13: the signed-in Member's Rule alerts ({@code JOURNAL_USE}) with how their Trades turned out, of the Trades
 * matching JRN-02's {@link TradeFilter}. Reads only the caller's rows, whatever the caller's roles. Not audited.
 */
@Service
public class MyRuleAlerts {

    public static final int MAX_SIZE = 100;

    private final RuleAlertStore store;

    public MyRuleAlerts(RuleAlertStore store) {
        this.store = store;
    }

    /** One page of the caller's alerts, newest first; {@code rule} (blank: both) is AFTER_LOSS or MAX_PER_DAY. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public RuleAlertPage listMyRuleAlerts(UUID member, TradeFilter filter, String rule, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        var chosen = rule(rule);
        return new RuleAlertPage(
                store.page(member, filter, chosen, page, size), page, size, store.count(member, filter, chosen));
    }

    /** One row per rule, in the order AFTER_LOSS, MAX_PER_DAY, a rule without alerts with zeros. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public List<RuleAlertSummary> summariseMyRuleAlerts(UUID member, TradeFilter filter) {
        var byRule = store.summary(member, filter).stream()
                .collect(Collectors.toMap(RuleAlertSummary::rule, Function.identity()));
        return Arrays.stream(Rule.values())
                .map(rule -> byRule.getOrDefault(rule, RuleAlertSummary.none(rule)))
                .toList();
    }

    private static Rule rule(String value) {
        try {
            return Rule.ofNullable(value);
        } catch (IllegalArgumentException unknown) {
            throw invalid(unknown.getMessage());
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
