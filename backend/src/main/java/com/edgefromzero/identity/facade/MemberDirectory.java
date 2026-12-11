package com.edgefromzero.identity.facade;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * How other modules show and check Members (ARCHITECTURE 6.1, Phase 2 decision 7): one batched read per page, in the
 * caller's transaction. Later features add {@code findByHandles} and {@code staffWith}.
 */
public interface MemberDirectory {

    /** The most ids one call takes: a page holds at most 100 rows, each with a few Members. */
    int MAX_IDS = 500;

    /**
     * A live Member (not deleted; also banned or muted). {@code roles} are role names ({@code MEMBER}, {@code AUTHOR},
     * {@code MODERATOR}, {@code ADMIN}); {@code avatarUrl} is {@code /media/…} or null; {@code mutedUntil} is the end of
     * the active Mute, or null.
     */
    record Member(
            UUID id,
            String handle,
            String displayName,
            @Nullable String avatarUrl,
            int trustLevel,
            Set<String> roles,
            @Nullable Instant mutedUntil) {

        public Member {
            roles = Set.copyOf(roles);
        }

        public boolean muted() {
            return mutedUntil != null;
        }
    }

    /**
     * The live Members among {@code ids}, by id; a deleted or unknown id is absent from the map. More than
     * {@link #MAX_IDS} ids is a programming error ({@link IllegalArgumentException}).
     */
    Map<UUID, Member> find(Set<UUID> ids);
}
