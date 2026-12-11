package com.edgefromzero.forum.subscription.api;

import com.edgefromzero.forum.subscription.domain.WatchLevel;
import jakarta.validation.constraints.NotNull;

/** The new Watch level of a Thread or a Category. */
public record SetSubscriptionRequest(@NotNull WatchLevel level) {}
