package com.edgefromzero.journal.account.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Trading accounts part of the owner's data export (Phase 3 plan, decision 32). */
@Component
public class TradingAccountExport {

    private final TradingAccountStore store;

    public TradingAccountExport(TradingAccountStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedTradingAccount> accountsOf(UUID userId) {
        return store.allOf(userId);
    }
}
