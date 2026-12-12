package com.edgefromzero.journal.plan.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Plans part of the owner's data export, each with its checklist answers (decision 32). */
@Component
public class TradePlanExport {

    private final TradePlanStore store;

    public TradePlanExport(TradePlanStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedTradePlan> plansOf(UUID userId) {
        return store.findAllOf(userId).stream().map(ExportedTradePlan::of).toList();
    }
}
