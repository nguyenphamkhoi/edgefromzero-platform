package com.edgefromzero.forum.thread.application;

import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.reaction.application.ReactionsView;
import com.edgefromzero.forum.readtracking.application.FirstUnread;
import com.edgefromzero.forum.readtracking.application.ReadState;
import com.edgefromzero.forum.tag.application.ThreadTag;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Maps Threads to their responses; Authors come from one batched {@code MemberDirectory} call per page, Tags from one
 * query per page.
 */
public final class ThreadViews {

    private ThreadViews() {}

    /** One directory call for the authors of {@code threads}; none when every Thread is a system Thread. */
    public static Map<UUID, MemberDirectory.Member> authorsOf(MemberDirectory members, Collection<Thread> threads) {
        var ids = new HashSet<UUID>();
        threads.stream().map(Thread::authorId).filter(Objects::nonNull).forEach(ids::add);
        return ids.isEmpty() ? Map.of() : members.find(ids);
    }

    public static ThreadView full(
            Thread thread,
            Category category,
            Map<UUID, MemberDirectory.Member> authors,
            @Nullable AcceptedAnswerView acceptedAnswer,
            ReactionsView reactions,
            List<ThreadTag> tags,
            @Nullable FirstUnread firstUnread) {
        var activity = thread.activity();
        var content = thread.content();
        return new ThreadView(
                thread.id(),
                thread.number(),
                thread.slug(),
                content.title(),
                content.bodyHtml(),
                category(category),
                author(thread, authors),
                thread.createdAt(),
                thread.editedAt(),
                activity.pinned(),
                activity.locked(),
                activity.replyCount(),
                activity.viewCount(),
                thread.solved(),
                thread.version(),
                acceptedAnswer,
                activity.status() == ThreadStatus.HIDDEN,
                reactions,
                tags,
                firstUnread,
                activity.status() == ThreadStatus.PENDING_APPROVAL);
    }

    static ThreadListItem listItem(
            Thread thread,
            Category category,
            Map<UUID, MemberDirectory.Member> authors,
            Map<UUID, List<ThreadTag>> tags,
            @Nullable ReadState readState) {
        var activity = thread.activity();
        return new ThreadListItem(
                thread.number(),
                thread.slug(),
                thread.content().title(),
                category(category),
                author(thread, authors),
                thread.createdAt(),
                activity.lastReplyAt(),
                activity.replyCount(),
                activity.viewCount(),
                activity.pinned(),
                activity.locked(),
                thread.solved(),
                tags.getOrDefault(thread.id(), List.of()),
                readState);
    }

    static ThreadCategory category(Category category) {
        var details = category.details();
        return new ThreadCategory(category.id(), category.slug(), details.name(), details.colour(), details.qaMode());
    }

    private static ThreadAuthor author(Thread thread, Map<UUID, MemberDirectory.Member> authors) {
        return author(thread.authorId(), authors);
    }

    /** The author {@code authorId} as shown; null for a system post (no id) or an account the directory does not know. */
    static ThreadAuthor author(UUID authorId, Map<UUID, MemberDirectory.Member> authors) {
        var member = authorId == null ? null : authors.get(authorId);
        if (member == null) {
            return null;
        }
        return new ThreadAuthor(
                member.id(), member.handle(), member.displayName(), member.avatarUrl(), member.trustLevel());
    }
}
