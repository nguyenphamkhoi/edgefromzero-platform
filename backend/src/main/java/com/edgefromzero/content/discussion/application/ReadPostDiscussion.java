package com.edgefromzero.content.discussion.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.PublicAuthor;
import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-08: every visitor reads the Discussion thread of a Published Post under it. The Post is found by its current Slug
 * only (a Draft, In review, Scheduled or Unpublished Post, an unknown or an old Slug is {@code 404 NOT_FOUND}); the
 * thread comes through {@code forum.facade.ThreadDirectory.discussionOf} (visible only), the Reply authors through one
 * {@code MemberDirectory} call.
 */
@Service
public class ReadPostDiscussion {

    private final PostStore posts;
    private final ThreadDirectory threads;
    private final MemberDirectory members;

    public ReadPostDiscussion(PostStore posts, ThreadDirectory threads, MemberDirectory members) {
        this.posts = posts;
        this.threads = threads;
        this.members = members;
    }

    @Transactional(readOnly = true)
    public PostDiscussionView viewPostDiscussion(String slug) {
        var post = posts.findPublishedBySlug(slug)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
        return new PostDiscussionView(
                threads.discussionOf(post.id()).map(this::thread).orElse(null));
    }

    private DiscussionThreadView thread(ThreadDirectory.Discussion discussion) {
        var authorIds = discussion.latestReplies().stream()
                .map(ThreadDirectory.DiscussionReply::authorId)
                .collect(Collectors.toSet());
        var authors = authorIds.isEmpty() ? Map.<UUID, MemberDirectory.Member>of() : members.find(authorIds);
        var replies = discussion.latestReplies().stream()
                .map(reply -> new DiscussionReplyView(
                        reply.number(), author(authors.get(reply.authorId())), reply.excerpt(), reply.createdAt()))
                .toList();
        return new DiscussionThreadView(
                discussion.number(),
                discussion.slug(),
                "/forum/t/" + discussion.number() + "/" + discussion.slug(),
                discussion.replyCount(),
                discussion.locked(),
                replies);
    }

    private static PublicAuthor author(MemberDirectory.Member member) {
        return member == null ? null : new PublicAuthor(member.handle(), member.displayName(), member.avatarUrl());
    }
}
