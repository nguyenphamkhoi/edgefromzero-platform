package com.edgefromzero.journal.instrument.application;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.instrument.domain.DefaultInstruments;
import com.edgefromzero.journal.instrument.domain.Instrument;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Copies the default Instruments into a Member's own list on first use (Phase 3 plan, decision 6): on the first read of
 * the list and on the first Trading account. Runs inside the caller's transaction; a Member who has any Instrument gets
 * nothing, and two first uses at once leave one row per symbol ({@code ON CONFLICT DO NOTHING}).
 */
@Component
public class InstrumentDefaults {

    private final InstrumentStore store;

    public InstrumentDefaults(InstrumentStore store) {
        this.store = store;
    }

    /** The number of defaults copied: seven on first use, 0 afterwards. */
    public int seedIfNone(UUID member, Instant now) {
        if (store.any(member)) {
            return 0;
        }
        var copies = DefaultInstruments.ALL.stream()
                .map(entry -> Instrument.fromDefault(Ids.newId(), member, entry, now))
                .toList();
        return store.insertIfAbsent(copies, member.toString());
    }
}
