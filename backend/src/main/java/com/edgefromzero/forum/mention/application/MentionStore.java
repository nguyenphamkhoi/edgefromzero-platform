package com.edgefromzero.forum.mention.application;

import com.edgefromzero.forum.mention.domain.MentionTarget;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** Persistence of {@code forum.mentions}. */
public interface MentionStore {

    /** The Members recorded for the post. */
    Set<UUID> mentionedIn(MentionTarget type, UUID targetId);

    /** Records the Members for the post; one already recorded is left as it is. */
    void insert(MentionTarget type, UUID targetId, Collection<UUID> userIds, Instant now);

    /** Deletes the post's rows of these Members. */
    void delete(MentionTarget type, UUID targetId, Collection<UUID> userIds);

    /** Deletes every row naming the Member (account deletion); how many rows went. */
    int deleteOfUser(UUID userId);
}
