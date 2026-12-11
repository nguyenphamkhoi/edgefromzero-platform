package com.edgefromzero.forum.subscription.application;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The {@code recipientIds} of {@code forum.reply.created} (Phase 2 decisions 19, 53; ADR 0031): the Members whose
 * effective level of the Thread is {@code WATCHING}, minus the Reply's author and minus the Members mentioned in that
 * Reply (they hear of it through the Mention). {@code MUTED} and {@code NORMAL} levels are never counted. Each Member
 * once, sorted, so the payload is stable. FRM-04's reply path passes no mentioned ids; FRM-05 passes them.
 */
@Component
public class RecipientPicker {

    private final SubscriptionStore store;

    public RecipientPicker(SubscriptionStore store) {
        this.store = store;
    }

    public List<UUID> recipientsOf(UUID threadId, UUID categoryId, UUID authorId, Set<UUID> mentionedIds) {
        Objects.requireNonNull(mentionedIds, "mentionedIds");
        return store.watchersOf(threadId, categoryId).stream()
                .filter(id -> !id.equals(authorId))
                .filter(id -> !mentionedIds.contains(id))
                .sorted()
                .toList();
    }
}
