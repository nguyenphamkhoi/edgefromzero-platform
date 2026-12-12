package com.edgefromzero.content.post.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.ReadingTime;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.content.topic.domain.Topic;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-12: every visitor reads the Published Posts, a page at a time or one by its Slug. A Draft, In review, Scheduled or
 * Unpublished Post is not found, as an unknown Slug is, through the same single lookup. A page reads the Posts, their
 * count and their Topics once each; the list shows no Author, the Post page reads its Author with one directory call.
 */
@Service
public class ReadPublicPosts {

    public static final int MAX_SIZE = 100;

    private final PostStore posts;
    private final TopicStore topics;
    private final MemberDirectory members;
    private final SeriesNavigation series;
    private final String tradingRepoUrl;

    public ReadPublicPosts(
            PostStore posts,
            TopicStore topics,
            MemberDirectory members,
            SeriesNavigation series,
            @Value("${platform.content.trading-repo-url}") String tradingRepoUrl) {
        this.posts = posts;
        this.topics = topics;
        this.members = members;
        this.series = series;
        this.tradingRepoUrl = tradingRepoUrl.endsWith("/")
                ? tradingRepoUrl.substring(0, tradingRepoUrl.length() - 1)
                : tradingRepoUrl;
    }

    /** Newest {@code published_at} first; {@code page} from 0, {@code size} 1–100, else {@code 400}. */
    @Transactional(readOnly = true)
    public PostSummaryPage listPublicPosts(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
        var found = posts.published(page, size);
        var topicsByPost = found.isEmpty() ? Map.<UUID, List<Topic>>of() : topics.topicsOf(ids(found));
        var items = found.stream()
                .map(post -> summary(post, topicsByPost.getOrDefault(post.id(), List.of())))
                .toList();
        return new PostSummaryPage(items, page, size, posts.countPublished());
    }

    /** The Published Post of {@code slug}; any other status or an unknown Slug is {@code 404 NOT_FOUND}. */
    @Transactional(readOnly = true)
    public PublicPost viewPublicPost(String slug) {
        var post = posts.findPublishedBySlug(slug)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
        var postTopics = topics.topicsOf(List.of(post.id())).getOrDefault(post.id(), List.of());
        var summary = summary(post, postTopics);
        var content = post.content();
        return new PublicPost(
                post.id(),
                summary.slug(),
                summary.title(),
                summary.displayTitle(),
                summary.kind(),
                summary.excerpt(),
                summary.coverUrl(),
                summary.coverAlt(),
                summary.topics(),
                summary.publishedAt(),
                summary.readingMinutes(),
                content.errorText(),
                post.body().html(),
                content.youtubeId(),
                content.repoRef(),
                repoUrl(content.repoRef()),
                post.updatedContentAt(),
                author(post),
                series.navigationOf(post.id()).orElse(null));
    }

    private static List<UUID> ids(List<Post> found) {
        return found.stream().map(Post::id).toList();
    }

    static PostSummary summary(Post post, List<Topic> postTopics) {
        var content = post.content();
        return new PostSummary(
                post.slug(),
                content.title(),
                content.displayTitle(),
                content.kind().value(),
                content.excerpt(),
                content.coverKey() == null ? null : new StorageKey(content.coverKey()).publicUrl(),
                content.coverAlt(),
                postTopics.stream()
                        .map(topic -> new TopicView(topic.slug(), topic.name()))
                        .toList(),
                post.publishedAt(),
                ReadingTime.minutes(post.body().text()));
    }

    /** {@code <base>/tree/<url-encoded Repo tag>}; null without a Repo tag (also the Preview page's, CMS-15). */
    public String repoUrl(String repoRef) {
        return repoRef == null ? null : tradingRepoUrl + "/tree/" + URLEncoder.encode(repoRef, StandardCharsets.UTF_8);
    }

    /** Null when the Post has no Author or the account is gone (not in the directory's answer): shown as the site. */
    private PublicAuthor author(Post post) {
        if (post.authorId() == null) {
            return null;
        }
        var member = members.find(Set.of(post.authorId())).get(post.authorId());
        return member == null ? null : new PublicAuthor(member.handle(), member.displayName(), member.avatarUrl());
    }
}
