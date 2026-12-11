package com.edgefromzero.forum.thread.application;

import com.edgefromzero.forum.subscription.application.SubscriptionStore;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The forum part of an account deletion (IDN-13, Phase 2 decision 33), run by {@code forum.account-deletion} in the
 * subscriber's transaction with its inbox row. Threads, Replies and reactions stay: their {@code author_id} keeps the
 * deleted account's id, which {@code MemberDirectory} no longer answers, so they show no author. The account's
 * subscriptions and forum settings go (FRM-10). Later features add their deletions here: read states and visit data
 * (FRM-11, FRM-13), open reports filed (FRM-12).
 */
@Service
public class ForumMemberErasure {

    private final SubscriptionStore subscriptions;

    public ForumMemberErasure(SubscriptionStore subscriptions) {
        this.subscriptions = subscriptions;
    }

    /** Keeps the member's Threads and Replies; deletes their subscriptions and settings (FRM-10). */
    @Transactional
    public void eraseMember(UUID userId) {
        subscriptions.deleteOfUser(userId);
    }
}
