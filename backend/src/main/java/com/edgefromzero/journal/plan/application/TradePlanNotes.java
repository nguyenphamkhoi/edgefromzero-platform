package com.edgefromzero.journal.plan.application;

import com.edgefromzero.journal.importing.application.TradesWithNotes;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** JRN-05's part of the undo confirmation of an import (decision 15): the Trades that have a Plan. */
@Component
class TradePlanNotes implements TradesWithNotes {

    private final TradePlanStore plans;

    TradePlanNotes(TradePlanStore plans) {
        this.plans = plans;
    }

    @Override
    public Set<UUID> withNotes(UUID userId, Collection<UUID> tradeIds) {
        return plans.tradesWithPlan(userId, tradeIds);
    }
}
