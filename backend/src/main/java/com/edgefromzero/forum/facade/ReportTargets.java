package com.edgefromzero.forum.facade;

import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The Thread behind a reported Thread or Reply, whatever its status, for the notifications about Reports (FRM-12): the
 * Moderators and the reporters saw the content, so a hidden or deleted target still has its title. Reads only, in the
 * caller's transaction.
 */
public interface ReportTargets {

    /**
     * The Thread of a reported {@code THREAD} or {@code REPLY} target; empty for a {@code MEMBER}, another type or an
     * unknown id.
     */
    Optional<ReportedThread> threadOf(String targetType, UUID targetId);

    /**
     * A reported target's Thread: its title, number and Slug, the Reply's number (null for the Thread itself), whether
     * the Thread is visible to everyone, and the target's author (null for a system Thread).
     */
    record ReportedThread(
            String title,
            long number,
            String slug,
            @Nullable Integer replyNumber,
            boolean visible,
            @Nullable UUID authorId) {}
}
