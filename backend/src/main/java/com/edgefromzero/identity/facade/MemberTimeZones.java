package com.edgefromzero.identity.facade;

import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The time zones of Members, for the server-side reads that need a Member's calendar day, weekday or week (Phase 3 plan
 * decision 12): JRN-13's rule alerts (the local day of "trades a day"), later JRN-10, JRN-11 and JRN-14. Reads only, in
 * the caller's transaction, and answers zones only.
 */
public interface MemberTimeZones {

    /** The most ids one call takes. */
    int MAX_IDS = 500;

    /**
     * One entry for every id of {@code ids}: the zone of the Member's profile; {@code UTC} for a profile without a zone
     * or with one the JVM does not know, and for an unknown or deleted account. More than {@link #MAX_IDS} ids is a
     * programming error ({@link IllegalArgumentException}).
     */
    Map<UUID, ZoneId> of(Set<UUID> ids);
}
