package com.edgefromzero.content.preview.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.PublicAuthor;
import com.edgefromzero.content.post.application.ReadPublicPosts;
import com.edgefromzero.content.post.application.TopicView;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostKind;
import com.edgefromzero.content.preview.domain.PreviewToken;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-15: anyone holding a valid Preview token reads the one Revision it pins, in any status of the Post (Draft, In
 * review, Unpublished included), without signing in. An unknown, expired or replaced token is one answer, {@code 404
 * PREVIEW_NOT_FOUND}. The raw token is hashed at once and never logged.
 */
@Service
public class ReadPostPreview {

    private final PreviewTokenStore tokens;
    private final PostRevisions revisions;
    private final PostStore posts;
    private final TopicStore topics;
    private final MemberDirectory members;
    private final ReadPublicPosts publicPosts;
    private final Clock clock;

    public ReadPostPreview(
            PreviewTokenStore tokens,
            PostRevisions revisions,
            PostStore posts,
            TopicStore topics,
            MemberDirectory members,
            ReadPublicPosts publicPosts,
            Clock clock) {
        this.tokens = tokens;
        this.revisions = revisions;
        this.posts = posts;
        this.topics = topics;
        this.members = members;
        this.publicPosts = publicPosts;
        this.clock = clock;
    }

    /**
     * {@code token} is the raw value of the link's fragment: {@value PreviewToken#RAW_LENGTH} characters, else {@code 400};
     * any value of that length is looked up, so a well-sized but malformed one is the same {@code 404}.
     */
    @Transactional(readOnly = true)
    public PostPreview readPostPreview(String token) {
        if (token == null || token.length() != PreviewToken.RAW_LENGTH) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "token must be 43 characters.");
        }
        var pin = tokens.findValid(PreviewToken.hash(token), clock.instant()).orElseThrow(ReadPostPreview::notFound);
        var revision = revisions.find(pin.postId(), pin.revisionNumber()).orElseThrow(ReadPostPreview::notFound);
        var post = posts.findById(pin.postId()).orElseThrow(ReadPostPreview::notFound);
        var content = post.content();
        var postTopics = topics.topicsOf(List.of(post.id())).getOrDefault(post.id(), List.of()).stream()
                .map(topic -> new TopicView(topic.slug(), topic.name()))
                .toList();
        var displayTitle = content.kind() == PostKind.GOTCHA && content.errorText() != null
                ? content.errorText()
                : revision.title();
        return new PostPreview(
                revision.title(),
                displayTitle,
                revision.excerpt(),
                content.kind().value(),
                content.errorText(),
                revision.bodyHtml(),
                postTopics,
                content.coverKey() == null ? null : new StorageKey(content.coverKey()).publicUrl(),
                content.coverAlt(),
                content.youtubeId(),
                content.repoRef(),
                publicPosts.repoUrl(content.repoRef()),
                author(post),
                revision.number(),
                revision.createdAt(),
                pin.expiresAt());
    }

    /** Null when the Post has no Author or the account is gone: shown as the site. */
    private PublicAuthor author(Post post) {
        if (post.authorId() == null) {
            return null;
        }
        var member = members.find(Set.of(post.authorId())).get(post.authorId());
        return member == null ? null : new PublicAuthor(member.handle(), member.displayName(), member.avatarUrl());
    }

    private static BusinessException notFound() {
        return new BusinessException(PreviewErrorCode.PREVIEW_NOT_FOUND, "This preview link is not valid.");
    }
}
