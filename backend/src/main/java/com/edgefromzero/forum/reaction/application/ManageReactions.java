package com.edgefromzero.forum.reaction.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.reaction.domain.OwnPostReactionException;
import com.edgefromzero.forum.reaction.domain.Reaction;
import com.edgefromzero.forum.reaction.domain.ReactionKind;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import com.edgefromzero.forum.reply.application.ReplyErrorCode;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.thread.application.ForumWriters;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-06: a Member who may write ({@code FORUM_PARTICIPATE}, no active Mute) toggles one of the five Reactions on someone
 * else's post: the row is deleted when present and inserted when absent. A locked Thread still takes Reactions; a hidden,
 * deleted or unknown post is {@code 404}; the post's author gets {@code 409 OWN_POST_REACTION}. No event and no audit
 * entry (counts are read by query, decision 21).
 */
@Service
public class ManageReactions {

    private final ReactionStore reactions;
    private final ThreadStore threads;
    private final ReplyStore replies;
    private final ForumWriters writers;
    private final PostReactions views;
    private final Clock clock;

    public ManageReactions(
            ReactionStore reactions,
            ThreadStore threads,
            ReplyStore replies,
            ForumWriters writers,
            PostReactions views,
            Clock clock) {
        this.reactions = reactions;
        this.threads = threads;
        this.replies = replies;
        this.writers = writers;
        this.views = views;
        this.clock = clock;
    }

    /** Toggles {@code kind} on the Thread's first post and answers the post's Reactions as the caller sees them. */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ReactionsView toggleThreadReaction(UUID memberId, long threadNumber, String kind) {
        var reactionKind = kind(kind);
        writers.checkMayWrite(memberId);
        var thread = visibleThread(threadNumber);
        toggle(ReactionTarget.THREAD, thread.id(), thread.authorId(), memberId, reactionKind);
        return views.ofThread(thread.id(), memberId);
    }

    /**
     * Toggles {@code kind} on the Thread's Reply {@code replyNumber}; a Reply that is unknown, deleted or not visible is
     * {@code 404 REPLY_NOT_FOUND}.
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ReactionsView toggleReplyReaction(UUID memberId, long threadNumber, int replyNumber, String kind) {
        var reactionKind = kind(kind);
        writers.checkMayWrite(memberId);
        var thread = visibleThread(threadNumber);
        var reply = replies.findByNumber(thread.id(), replyNumber)
                .filter(Reply::answerable)
                .orElseThrow(() -> new BusinessException(ReplyErrorCode.REPLY_NOT_FOUND, "Reply not found."));
        toggle(ReactionTarget.REPLY, reply.id(), reply.authorId(), memberId, reactionKind);
        return views.ofReplies(List.of(reply.id()), memberId).getOrDefault(reply.id(), ReactionsView.none());
    }

    /**
     * Deletes the row, or inserts it when there was none. Two simultaneous toggles of one kind by one member end in one
     * row or none: the insert leaves a row that the other one inserted first.
     */
    private void toggle(ReactionTarget type, UUID targetId, UUID authorId, UUID memberId, ReactionKind kind) {
        Reaction reaction;
        try {
            reaction = Reaction.on(type, targetId, authorId, memberId, kind);
        } catch (OwnPostReactionException own) {
            throw new BusinessException(ReactionErrorCode.OWN_POST_REACTION, own.getMessage());
        }
        if (!reactions.delete(reaction)) {
            reactions.insert(reaction, clock.instant());
        }
    }

    private Thread visibleThread(long threadNumber) {
        return threads.findVisibleByNumber(threadNumber)
                .orElseThrow(() -> new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found."));
    }

    private static ReactionKind kind(String code) {
        return ReactionKind.fromCode(code)
                .orElseThrow(() -> new BusinessException(
                        CommonErrorCode.VALIDATION_FAILED,
                        "kind must be one of thumbs_up, heart, target, bulb, laugh."));
    }
}
