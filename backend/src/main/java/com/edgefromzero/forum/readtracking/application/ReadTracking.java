package com.edgefromzero.forum.readtracking.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.readtracking.domain.ReadPositionRejectedException;
import com.edgefromzero.forum.readtracking.domain.SeenPing;
import com.edgefromzero.forum.reply.application.ReadReplies;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-15: a logged-in Member's Read position per Thread and their Visit data. The "seen" ping of a Thread page moves the
 * position forward only and feeds the Visit data; Thread lists and the Thread page read Unread counts and the first
 * Unread Reply. Reading is not a write in the forum's sense: a muted or banned Member keeps reading and their position.
 * Every date and instant comes from the {@link Clock}. No event.
 */
@Service
public class ReadTracking {

    private final ReadStateStore states;
    private final MemberActivityStore activity;
    private final Clock clock;

    public ReadTracking(ReadStateStore states, MemberActivityStore activity, Clock clock) {
        this.states = states;
        this.activity = activity;
        this.clock = clock;
    }

    /**
     * The Member has read the visible Thread {@code threadNumber} up to Reply {@code lastReadNumber} (0 = the first post
     * only). A number below 0 or above the highest shown Reply is {@code 400 VALIDATION_FAILED}; an unknown or hidden
     * Thread is {@code 404 THREAD_NOT_FOUND}. An older ping leaves the position where it is; the Visit data gets the day
     * and, at most once a minute, a Reading minute.
     */
    @Transactional
    public void markThreadSeen(UUID memberId, long threadNumber, int lastReadNumber) {
        var ping = ping(lastReadNumber, clock.instant());
        var thread = states.findSeenThread(threadNumber)
                .orElseThrow(() -> new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found."));
        try {
            ping.checkWithin(thread.highestNumber());
        } catch (ReadPositionRejectedException rejected) {
            throw invalid(rejected);
        }
        states.advance(memberId, thread.id(), ping.lastReadNumber(), ping.at());
        activity.recordVisit(memberId, ping.day());
        activity.countReadingMinute(memberId, ping.at(), ping.minuteCountedBy());
    }

    /** The author of a new Thread starts at position 0: the first post is theirs, every Reply after it is Unread. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void threadStarted(UUID authorId, UUID threadId, Instant at) {
        states.advance(authorId, threadId, 0, at);
    }

    /**
     * The author of Reply {@code replyNumber} moves to it only when they had read every earlier shown Reply, so their own
     * post never marks other Members' Replies as read. Called under the Thread's row lock, in the Reply's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void replyPosted(UUID authorId, UUID threadId, int replyNumber, Instant at) {
        states.advanceAuthor(authorId, threadId, replyNumber, at);
    }

    /** The viewer's Read state of each Thread, in one query; empty for a guest ({@code viewerId} null). */
    @Transactional(readOnly = true)
    public Map<UUID, ReadState> readStatesOf(@Nullable UUID viewerId, Collection<UUID> threadIds) {
        if (viewerId == null || threadIds.isEmpty()) {
            return Map.of();
        }
        return states.readStates(viewerId, threadIds);
    }

    /** The viewer's first Unread Reply of the Thread with its page of 20; null for a guest or when nothing is Unread. */
    @Transactional(readOnly = true)
    @Nullable
    public FirstUnread firstUnreadOf(@Nullable UUID viewerId, UUID threadId) {
        if (viewerId == null) {
            return null;
        }
        return states.firstUnread(viewerId, threadId, ReadReplies.DEFAULT_SIZE).orElse(null);
    }

    /** The forum part of an account deletion: the Member's Read positions and Visit data go. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void eraseMember(UUID userId) {
        states.deleteOf(userId);
        activity.delete(userId);
    }

    private static SeenPing ping(int lastReadNumber, Instant at) {
        try {
            return new SeenPing(lastReadNumber, at);
        } catch (ReadPositionRejectedException rejected) {
            throw invalid(rejected);
        }
    }

    private static BusinessException invalid(ReadPositionRejectedException rejected) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
    }
}
