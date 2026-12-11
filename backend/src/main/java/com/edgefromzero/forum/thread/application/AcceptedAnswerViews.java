package com.edgefromzero.forum.thread.application;

import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.readtracking.application.FirstUnread;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Thread page with its Accepted answer (FRM-07): one read of the accepted Reply and one {@code MemberDirectory} call
 * for the Thread's author and the answer's author together. An accepted Reply that is no longer shown (a hide or a
 * deletion clears it in the same transaction, so only a race leaves one) is left out. The first post's Reactions
 * (FRM-06) come from {@link PostReactions}, its Tags (FRM-02) from {@link ThreadTags}; the reader's first Unread Reply
 * (FRM-15) is passed in by the caller that reads it.
 */
@Component
public class AcceptedAnswerViews {

    private final AcceptedAnswerStore answers;
    private final MemberDirectory members;
    private final PostReactions reactions;
    private final ThreadTags tags;

    public AcceptedAnswerViews(
            AcceptedAnswerStore answers, MemberDirectory members, PostReactions reactions, ThreadTags tags) {
        this.answers = answers;
        this.members = members;
        this.reactions = reactions;
        this.tags = tags;
    }

    /**
     * The full view of {@code thread} in {@code category}, with {@code acceptedAnswer} filled when one is set;
     * {@code viewerId} (null for a guest) fills the {@code mine} of the Reactions.
     */
    public ThreadView full(Thread thread, Category category, @Nullable UUID viewerId) {
        return full(thread, category, viewerId, null);
    }

    /** As {@link #full(Thread, Category, UUID)}, with the viewer's {@code firstUnread} (FRM-15; null for a guest). */
    public ThreadView full(
            Thread thread, Category category, @Nullable UUID viewerId, @Nullable FirstUnread firstUnread) {
        var answer = thread.acceptedReplyId() == null
                ? null
                : answers.findById(thread.acceptedReplyId())
                        .filter(AcceptedAnswerStore.AnswerReply::shown)
                        .orElse(null);
        var ids = new HashSet<UUID>();
        if (thread.authorId() != null) {
            ids.add(thread.authorId());
        }
        if (answer != null) {
            ids.add(answer.authorId());
        }
        Map<UUID, MemberDirectory.Member> authors = ids.isEmpty() ? Map.of() : members.find(ids);
        var view = answer == null
                ? null
                : new AcceptedAnswerView(
                        answer.number(),
                        ThreadViews.author(answer.authorId(), authors),
                        answer.bodyHtml(),
                        answer.createdAt());
        return ThreadViews.full(
                thread,
                category,
                authors,
                view,
                reactions.ofThread(thread.id(), viewerId),
                tags.of(thread.id()),
                firstUnread);
    }
}
