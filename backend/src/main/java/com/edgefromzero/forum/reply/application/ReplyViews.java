package com.edgefromzero.forum.reply.application;

import com.edgefromzero.forum.reaction.application.ReactionsView;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.thread.application.ThreadAuthor;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Maps Replies to their responses; Authors come from one batched {@code MemberDirectory} call per page. */
public final class ReplyViews {

    private ReplyViews() {}

    /** One directory call for the authors of the Replies not deleted; none when there is no such Reply. */
    public static Map<UUID, MemberDirectory.Member> authorsOf(MemberDirectory members, Collection<Reply> replies) {
        var ids = replies.stream()
                .filter(reply -> !reply.deleted())
                .map(Reply::authorId)
                .collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : members.find(ids);
    }

    /** A Reply without Reactions (a new one). */
    public static ReplyView view(Reply reply, Map<UUID, MemberDirectory.Member> authors) {
        return view(reply, authors, Map.of());
    }

    /** {@code reactions} by Reply id; a Reply absent from it has none, a deleted one shows none. */
    public static ReplyView view(
            Reply reply, Map<UUID, MemberDirectory.Member> authors, Map<UUID, ReactionsView> reactions) {
        if (reply.deleted()) {
            return new ReplyView(
                    reply.id(),
                    reply.number(),
                    reply.replyToNumber(),
                    null,
                    null,
                    reply.createdAt(),
                    null,
                    true,
                    reply.version(),
                    reply.status() == ReplyStatus.HIDDEN,
                    ReactionsView.none(),
                    reply.status() == ReplyStatus.PENDING_APPROVAL);
        }
        return new ReplyView(
                reply.id(),
                reply.number(),
                reply.replyToNumber(),
                author(authors.get(reply.authorId())),
                reply.body().html(),
                reply.createdAt(),
                reply.editedAt(),
                false,
                reply.version(),
                reply.status() == ReplyStatus.HIDDEN,
                reactions.getOrDefault(reply.id(), ReactionsView.none()),
                reply.status() == ReplyStatus.PENDING_APPROVAL);
    }

    private static ThreadAuthor author(MemberDirectory.Member member) {
        if (member == null) {
            return null;
        }
        return new ThreadAuthor(
                member.id(), member.handle(), member.displayName(), member.avatarUrl(), member.trustLevel());
    }
}
