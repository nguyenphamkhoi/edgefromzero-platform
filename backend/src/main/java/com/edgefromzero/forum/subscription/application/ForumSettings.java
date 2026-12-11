package com.edgefromzero.forum.subscription.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-10: the signed-in account's forum settings ({@code /account/preferences}); for now Auto-watch only, on by default.
 * Own row only; any signed-in account. No audit entry.
 */
@Service
public class ForumSettings {

    private final SubscriptionStore store;
    private final Clock clock;

    public ForumSettings(SubscriptionStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ForumSettingsView getMyForumSettings(UUID member) {
        return new ForumSettingsView(store.autoWatchOf(member).orElse(Subscriptions.AUTO_WATCH_DEFAULT));
    }

    @Transactional
    public ForumSettingsView setMyForumSettings(UUID member, Boolean autoWatch) {
        if (autoWatch == null) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "autoWatch is required.");
        }
        store.saveAutoWatch(member, autoWatch, clock.instant());
        return new ForumSettingsView(autoWatch);
    }

    /** The account's forum settings: whether new Threads and Replies of theirs make them Watching. */
    public record ForumSettingsView(boolean autoWatch) {}
}
