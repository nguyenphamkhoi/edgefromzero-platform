package com.edgefromzero.journal.instrument.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Instruments part of the owner's data export (Phase 3 plan, decision 32). */
@Component
public class InstrumentExport {

    private final InstrumentStore store;

    public InstrumentExport(InstrumentStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedInstrument> instrumentsOf(UUID userId) {
        return store.allOf(userId);
    }
}
