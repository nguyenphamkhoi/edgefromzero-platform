package com.edgefromzero.journal.mistake.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Mistakes part of the owner's data export (Phase 3 plan, decision 32): each Mistake, retired ones included, with
 * the Trades that have it and their estimated costs in R.
 */
@Component
public class MistakeExport {

    private final MistakeStore store;

    public MistakeExport(MistakeStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedMistake> mistakesOf(UUID userId) {
        return store.exportOf(userId);
    }
}
