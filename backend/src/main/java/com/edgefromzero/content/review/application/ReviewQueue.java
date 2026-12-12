package com.edgefromzero.content.review.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.application.AuthorView;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.TopicView;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.review.application.ReviewItemView.ReviewBase;
import com.edgefromzero.content.review.application.ReviewItemView.ReviewPost;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADM-07, the Review queue: an Administrator ({@code POST_PUBLISH}, which needs {@code mfa}) lists the Posts in review,
 * oldest submission first, and views one with its last published Revision for the diff. Both are reads; approving,
 * scheduling and sending back stay CMS-02's {@code PostWorkflow} endpoints.
 */
@Service
public class ReviewQueue {

    public static final int MAX_SIZE = 100;

    private final ReviewQueueStore queue;
    private final PostStore posts;
    private final PostRevisions revisions;
    private final TopicStore topics;
    private final MemberDirectory members;

    public ReviewQueue(
            ReviewQueueStore queue,
            PostStore posts,
            PostRevisions revisions,
            TopicStore topics,
            MemberDirectory members) {
        this.queue = queue;
        this.posts = posts;
        this.revisions = revisions;
        this.topics = topics;
        this.members = members;
    }

    /** One page of the Posts in review: one query for the rows, one count and one directory call for the Authors. */
    @PreAuthorize("hasAuthority('POST_PUBLISH')")
    @Transactional(readOnly = true)
    public ReviewQueuePage listReviewQueue(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
        var rows = queue.page(page, size);
        var who = authors(rows.stream()
                .map(ReviewQueueStore.QueueRow::authorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        var items = rows.stream()
                .map(row -> new ReviewQueueItem(
                        row.id(),
                        row.title(),
                        row.kind(),
                        row.excerpt(),
                        author(row.authorId(), who),
                        row.submittedAt(),
                        row.revisionNumber(),
                        row.republication()))
                .toList();
        return new ReviewQueuePage(items, page, size, queue.count());
    }

    /** A Post in review with its last published Revision; a Post in any other state answers {@code 404}. */
    @PreAuthorize("hasAuthority('POST_PUBLISH')")
    @Transactional(readOnly = true)
    public ReviewItemView viewReviewItem(UUID postId) {
        var post = posts.findById(postId)
                .filter(found -> found.status() == PostStatus.IN_REVIEW)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not in review."));
        var content = post.content();
        var submission = queue.newestSubmission(postId);
        var who = authors(post.authorId() == null ? Set.of() : Set.of(post.authorId()));
        var topicViews = topics.topicsOf(List.of(postId)).getOrDefault(postId, List.of()).stream()
                .map(topic -> new TopicView(topic.slug(), topic.name()))
                .toList();
        var view = new ReviewPost(
                post.id(),
                content.title(),
                content.excerpt(),
                content.kind().value(),
                content.errorText(),
                topicViews,
                post.body().html(),
                content.coverKey(),
                content.coverAlt(),
                content.youtubeId(),
                content.repoRef(),
                author(post.authorId(), who),
                submission.map(ReviewQueueStore.Submission::number).orElse(null),
                submission.map(ReviewQueueStore.Submission::at).orElse(post.updatedAt()),
                post.version());
        var base = revisions
                .lastPublished(postId)
                .map(revision -> new ReviewBase(
                        revision.number(),
                        revision.title(),
                        revision.excerpt(),
                        revision.bodyHtml(),
                        revision.createdAt()))
                .orElse(null);
        return new ReviewItemView(view, base);
    }

    private Map<UUID, MemberDirectory.Member> authors(Set<UUID> ids) {
        return ids.isEmpty() ? Map.of() : members.find(ids);
    }

    /** Null when the Post has no Author any more or the account is deleted. */
    private static AuthorView author(UUID authorId, Map<UUID, MemberDirectory.Member> who) {
        var member = authorId == null ? null : who.get(authorId);
        return member == null
                ? null
                : new AuthorView(member.id(), member.handle(), member.displayName(), member.avatarUrl());
    }
}
