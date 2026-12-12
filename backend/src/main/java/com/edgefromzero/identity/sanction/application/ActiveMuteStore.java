package com.edgefromzero.identity.sanction.application;

import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

/** ADM-04: reads the active Mutes of live accounts; every call runs in the caller's transaction. */
public interface ActiveMuteStore {

    /** Soonest end first (an open-ended one last), then by sanction id; {@code q} matches handle or display name. */
    List<ActiveMute> activeMutes(@Nullable String q, Instant now, long offset, int limit);

    long countActiveMutes(@Nullable String q, Instant now);
}
