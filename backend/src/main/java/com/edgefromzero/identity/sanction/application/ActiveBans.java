package com.edgefromzero.identity.sanction.application;

import java.time.Instant;
import java.util.UUID;

/** The one question login and refresh ask: is this account banned right now? */
@FunctionalInterface
public interface ActiveBans {

    boolean isBanned(UUID userId, Instant now);
}
