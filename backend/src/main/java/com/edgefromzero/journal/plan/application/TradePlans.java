package com.edgefromzero.journal.plan.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.journal.plan.domain.PlanDetails;
import com.edgefromzero.journal.plan.domain.TradePlan;
import com.edgefromzero.journal.setup.application.SetupErrorCode;
import com.edgefromzero.journal.setup.application.SetupStore;
import com.edgefromzero.journal.trade.application.TradeErrorCode;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-05: a Member writes the Plan of their Trade, the structured reason for taking it ({@code JOURNAL_USE}), in every
 * status of the Trade. Another member's Trade answers {@code 404 TRADE_NOT_FOUND}, whatever the caller's roles (ADR
 * 0024). The Plan's Setup is the Trade's: saving a Plan with another Setup changes the Trade's in the same transaction.
 * Not audited, no event.
 */
@Service
public class TradePlans {

    private final TradePlanStore plans;
    private final SetupStore setups;
    private final Clock clock;

    public TradePlans(TradePlanStore plans, SetupStore setups, Clock clock) {
        this.plans = plans;
        this.setups = setups;
        this.clock = clock;
    }

    /** The Plan of the caller's Trade; every field empty (and the Trade's Setup) when none is written. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public TradePlanView getTradePlan(UUID member, UUID tradeId) {
        var trade = plans.findTrade(member, tradeId).orElseThrow(TradePlans::tradeNotFound);
        var details = plans.find(member, tradeId).map(TradePlan::details).orElse(PlanDetails.EMPTY);
        return TradePlanView.of(trade.setupId(), details);
    }

    /**
     * Replaces the Plan of the caller's Trade as a whole. {@code setupId} becomes the Trade's Setup: a Setup newly chosen
     * must be the caller's ({@code 404 SETUP_NOT_FOUND}) and active ({@code 409 SETUP_RETIRED}); the one already on the
     * Trade stays even when retired; null clears it.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public TradePlanView saveTradePlan(UUID member, UUID tradeId, UUID setupId, PlanCommand command) {
        var details = command.details();
        var trade = plans.lockTrade(member, tradeId).orElseThrow(TradePlans::tradeNotFound);
        var now = clock.instant();
        if (!Objects.equals(setupId, trade.setupId())) {
            if (setupId != null) {
                activeSetup(member, setupId);
            }
            plans.changeSetup(member, tradeId, setupId, now, member.toString());
        }
        plans.save(TradePlan.written(tradeId, member, details, now));
        return TradePlanView.of(setupId, details);
    }

    private void activeSetup(UUID member, UUID id) {
        var setup = setups.findOwned(member, id)
                .orElseThrow(() -> new BusinessException(SetupErrorCode.SETUP_NOT_FOUND, "Setup not found."));
        if (!setup.active()) {
            throw new BusinessException(
                    TradeErrorCode.SETUP_RETIRED, "This setup is retired; make it active again to choose it.");
        }
    }

    private static BusinessException tradeNotFound() {
        return new BusinessException(TradeErrorCode.TRADE_NOT_FOUND, "Trade not found.");
    }
}
