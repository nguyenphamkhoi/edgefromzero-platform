package com.edgefromzero.journal.setup.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Setups part of the owner's data export (Phase 3 plan, decision 32): each Setup as its owner reads it, by name. */
@Component
public class SetupExport {

    private final SetupStore store;

    public SetupExport(SetupStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<SetupView> setupsOf(UUID userId) {
        return store.findAllOf(userId).stream().map(SetupView::of).toList();
    }
}
