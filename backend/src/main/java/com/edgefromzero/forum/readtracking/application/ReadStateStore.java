package com.edgefromzero.forum.readtracking.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code forum.read_states}, with the reads of {@code forum.threads} and {@code forum.replies} it needs. */
public interface ReadStateStore {

    /**
     * A visible, not deleted Thread by its number: its id and the highest number of its shown Replies (deleted placeholders
     * included, hidden ones not; 0 without any), read in one statement.
     */
    Optional<SeenThread> findSeenThread(long threadNumber);

    /** Stores {@code max(stored, lastReadNumber)} by one atomic upsert; the position never moves back. */
    void advance(UUID userId, UUID threadId, int lastReadNumber, Instant at);

    /**
     * Moves the author of Reply {@code replyNumber} to it only when no shown, not deleted Reply below it is unread for
     * them (a missing row counting as position 0), in one statement; otherwise nothing changes.
     */
    void advanceAuthor(UUID userId, UUID threadId, int replyNumber, Instant at);

    /** The Member's Read state of each Thread in one grouped query; every id gets an entry. */
    Map<UUID, ReadState> readStates(UUID userId, Collection<UUID> threadIds);

    /** The lowest shown, not deleted Reply above the Member's position (0 when they have none), with its page. */
    Optional<FirstUnread> firstUnread(UUID userId, UUID threadId, int pageSize);

    /** Deletes every row of the Member; the number deleted. */
    int deleteOf(UUID userId);

    /** The Member's positions for their data export, by Thread number. */
    List<ExportedReadThread> readThreadsOf(UUID userId);

    /** A Thread a ping can be about: its id and its highest shown Reply number. */
    record SeenThread(UUID id, int highestNumber) {}

    /** A Read position in the Member's data export. */
    record ExportedReadThread(long threadNumber, int lastReadNumber) {}
}
