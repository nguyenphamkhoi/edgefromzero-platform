package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.mistake.domain.DefaultMistakes;
import com.edgefromzero.journal.mistake.domain.Mistake;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Copies the default Mistakes into a Member's own list on the first read (Phase 3 plan, decision 6). Runs inside the
 * caller's transaction; a Member who has a copy of any default gets nothing, and two first reads at once leave each
 * default once ({@code ON CONFLICT DO NOTHING}). A custom Mistake created before the first read keeps its name: the
 * default of that name is skipped.
 */
@Component
public class MistakeDefaults {

    private final MistakeStore store;

    public MistakeDefaults(MistakeStore store) {
        this.store = store;
    }

    /** The number of defaults copied: fourteen on first use, 0 afterwards. */
    public int seedIfNone(UUID member, Instant now) {
        if (store.anyDefault(member)) {
            return 0;
        }
        var copies = DefaultMistakes.ALL.stream()
                .map(entry -> Mistake.fromDefault(Ids.newId(), member, entry, now))
                .toList();
        return store.insertIfAbsent(copies, member.toString());
    }
}
