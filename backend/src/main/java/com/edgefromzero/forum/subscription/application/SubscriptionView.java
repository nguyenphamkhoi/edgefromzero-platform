package com.edgefromzero.forum.subscription.application;

import com.edgefromzero.forum.subscription.domain.EffectiveLevel;
import com.edgefromzero.forum.subscription.domain.WatchLevel;

/**
 * The signed-in Member's effective Watch level of a Thread or a Category; {@code inherited} is true when it comes from
 * the Category or the default instead of a row for the target itself.
 */
public record SubscriptionView(WatchLevel level, boolean inherited) {

    static SubscriptionView of(EffectiveLevel effective) {
        return new SubscriptionView(effective.level(), effective.inherited());
    }
}
