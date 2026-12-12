package com.edgefromzero.identity.facade;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * How other modules show and check Members (ARCHITECTURE 6.1, Phase 2 decision 7): one batched read per page, in the
 * caller's transaction. {@code findByHandles} came with FRM-05; FRM-12 adds {@code staffWith}.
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

    /**
     * The live Members whose handle is among {@code handles} (FRM-05, Phase 2 decision 54), by handle in lower case;
     * handles are matched in lower case, and an unknown handle or a deleted account is absent from the map. Banned and
     * muted Members are included. More than {@link #MAX_IDS} handles is a programming error
     * ({@link IllegalArgumentException}).
     */
    Map<String, Member> findByHandles(Set<String> handles);

    /**
     * FRM-12: the ids of the live, unbanned accounts holding {@code role}, a role name ({@code MODERATOR}, {@code ADMIN},
     * as in {@link Member#roles()}); notification names the staff it tells of the Moderation queue with it. An unknown
     * role name is a programming error ({@link IllegalArgumentException}).
     */
    Set<UUID> staffWith(String role);
}
