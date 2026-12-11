package com.edgefromzero.forum.thread.application;

import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The Thread page with its Accepted answer (FRM-07): one read of the accepted Reply and one {@code MemberDirectory} call
 * for the Thread's author and the answer's author together. An accepted Reply that is no longer shown (a hide or a
 * deletion clears it in the same transaction, so only a race leaves one) is left out.
 */
@Component
public class AcceptedAnswerViews {

    private final AcceptedAnswerStore answers;
    private final MemberDirectory members;

    public AcceptedAnswerViews(AcceptedAnswerStore answers, MemberDirectory members) {
        this.answers = answers;
        this.members = members;
    }

    /** The full view of {@code thread} in {@code category}, with {@code acceptedAnswer} filled when one is set. */
    public ThreadView full(Thread thread, Category category) {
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
        return ThreadViews.full(thread, category, authors, view);
    }
}
