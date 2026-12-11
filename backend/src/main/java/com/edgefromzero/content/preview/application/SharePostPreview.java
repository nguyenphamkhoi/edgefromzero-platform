package com.edgefromzero.content.preview.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.content.ContentModuleConfig;
import com.edgefromzero.content.post.application.PostRevisionStore;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.content.post.domain.RevisionReason;
import com.edgefromzero.content.preview.domain.PreviewToken;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-15: an Author shares a Preview link of their own Post ({@code POST_WRITE}; a holder of {@code POST_PUBLISH}
 * reaches every Post, another Author's Post answers {@code 404}). Issuing pins the Post's current title, Excerpt and body:
 * the newest Revision when it holds the same three, otherwise a new {@code PREVIEW} Revision written first under the
 * Post's row lock. The new token replaces every earlier one of the Post (Phase 2 decision 26), and the issue is audited
 * as {@code post.preview-shared} without the token. Works in every status.
 */
@Service
public class SharePostPreview {

    public static final String ACTION = "post.preview-shared";
    static final String TARGET = "post";

    private final PreviewTokenStore tokens;
    private final PostStore posts;
    private final PostRevisions revisions;
    private final PostRevisionStore revisionStore;
    private final MemberDirectory members;
    private final AuditRecorder audit;
    private final Clock clock;
    private final String publicUrl;

    public SharePostPreview(
            PreviewTokenStore tokens,
            PostStore posts,
            PostRevisions revisions,
            PostRevisionStore revisionStore,
            MemberDirectory members,
            AuditRecorder audit,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.tokens = tokens;
        this.posts = posts;
        this.revisions = revisions;
        this.revisionStore = revisionStore;
        this.members = members;
        this.audit = audit;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** A new Preview link of the Post, valid for 7 days; the raw token is in the answer only. */
    @PreAuthorize("hasAuthority('POST_WRITE')")
    @Transactional
    public PreviewLink sharePostPreview(PreviewActor actor, UUID postId) {
        if (!tokens.lockPost(postId)) {
            throw notFound();
        }
        var post = posts.findById(postId)
                .filter(found -> found.reachableBy(actor.id(), actor.seesAll()))
                .orElseThrow(SharePostPreview::notFound);
        // PostgreSQL keeps microseconds: the answer's expiry is the stored one.
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var number = pinnedRevision(post, actor, now);
        var token = PreviewToken.generate();
        var expiresAt = now.plus(PreviewToken.VALIDITY);
        tokens.replace(postId, token.hash(), number, expiresAt, now);
        record(actor, post.id(), number, expiresAt, now);
        return new PreviewLink(publicUrl + "/preview#token=" + token.raw(), number, expiresAt);
    }

    /** The newest Revision when it holds the Post's current title, Excerpt and body; otherwise a new PREVIEW one. */
    private int pinnedRevision(Post post, PreviewActor actor, Instant now) {
        var latest = revisions.latestNumber(post.id());
        if (latest > 0
                && revisions
                        .find(post.id(), latest)
                        .filter(r -> sameContent(r, post))
                        .isPresent()) {
            return latest;
        }
        return revisionStore.append(post, RevisionReason.PREVIEW, actor.id().toString(), now);
    }

    static boolean sameContent(PostRevision revision, Post post) {
        var content = post.content();
        return revision.title().equals(content.title())
                && revision.excerpt().equals(content.excerpt())
                && revision.bodyHtml().equals(post.body().html());
    }

    private void record(PreviewActor actor, UUID postId, int number, Instant expiresAt, Instant at) {
        var after = new LinkedHashMap<String, Object>();
        after.put("revisionNumber", number);
        after.put("expiresAt", expiresAt.toString());
        audit.record(
                ContentModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(), label(actor.id()), ACTION, TARGET, postId.toString(), actor.ip(), null, after, at));
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(UUID actorId) {
        Map<UUID, MemberDirectory.Member> found = members.find(Set.of(actorId));
        var member = found.get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found.");
    }
}
