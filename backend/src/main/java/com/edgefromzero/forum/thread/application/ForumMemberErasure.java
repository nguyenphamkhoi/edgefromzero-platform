package com.edgefromzero.forum.thread.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The forum part of an account deletion (IDN-13, Phase 2 decision 33), run by {@code forum.account-deletion} in the
 * subscriber's transaction with its inbox row. Threads, Replies and reactions stay: their {@code author_id} keeps the
 * deleted account's id, which {@code MemberDirectory} no longer answers, so they show no author. Later features add their
 * deletions here: subscriptions (FRM-10), read states and visit data (FRM-11, FRM-13), open reports filed (FRM-12).
 */
@Service
public class ForumMemberErasure {

    /** Nothing of the account is stored by FRM-03 or FRM-04 that must go; its Threads and Replies are kept. */
    @Transactional
    public void eraseMember(UUID userId) {
        // FRM-03 and FRM-04 keep the member's Threads and Replies; later features delete their personal rows here.
    }
}
