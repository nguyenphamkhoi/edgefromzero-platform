package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Maps Posts to what the API shows; the Topics and Authors of a whole page are passed in, read once per page. */
final class PostViews {

    private PostViews() {}

    /** {@code reviewComment}: the send-back Review comment, passed only while the Post is a Draft. */
    static PostView full(
            Post post, List<Topic> topics, Map<UUID, MemberDirectory.Member> authors, String reviewComment) {
        var content = post.content();
        return new PostView(
                post.id(),
                post.slug(),
                content.title(),
                content.excerpt(),
                content.kind().value(),
                content.errorText(),
                post.body().html(),
                topicViews(topics),
                post.status(),
                content.coverKey(),
                content.coverAlt(),
                content.youtubeId(),
                content.repoRef(),
                author(post.authorId(), authors),
                post.publishedAt(),
                post.scheduledAt(),
                post.firstPublishedAt(),
                post.slugFrozen(),
                post.updatedContentAt(),
                post.createdAt(),
                post.updatedAt(),
                post.version(),
                post.status() == PostStatus.DRAFT ? reviewComment : null);
    }

    /** {@code views}: the Post's Views (CMS-13), daily totals plus raw rows. */
    static PostListItem listItem(Post post, List<Topic> topics, Map<UUID, MemberDirectory.Member> authors, long views) {
        var content = post.content();
        return new PostListItem(
                post.id(),
                post.slug(),
                content.title(),
                content.excerpt(),
                content.kind().value(),
                content.errorText(),
                topicViews(topics),
                post.status(),
                content.coverKey(),
                content.coverAlt(),
                content.youtubeId(),
                content.repoRef(),
                author(post.authorId(), authors),
                post.publishedAt(),
                post.scheduledAt(),
                post.firstPublishedAt(),
                post.slugFrozen(),
                post.updatedContentAt(),
                post.createdAt(),
                post.updatedAt(),
                post.version(),
                views);
    }

    private static List<TopicView> topicViews(List<Topic> topics) {
        return topics == null
                ? List.of()
                : topics.stream()
                        .map(topic -> new TopicView(topic.slug(), topic.name()))
                        .toList();
    }

    /** Null when the Post has no Author any more or the account is deleted (not in the directory's answer). */
    private static AuthorView author(UUID authorId, Map<UUID, MemberDirectory.Member> authors) {
        if (authorId == null) {
            return null;
        }
        var member = authors.get(authorId);
        return member == null
                ? null
                : new AuthorView(member.id(), member.handle(), member.displayName(), member.avatarUrl());
    }
}
