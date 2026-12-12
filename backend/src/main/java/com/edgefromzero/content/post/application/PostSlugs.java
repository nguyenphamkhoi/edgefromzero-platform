package com.edgefromzero.content.post.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.ContentModuleConfig;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.post.domain.Slugs;
import com.edgefromzero.content.redirect.application.ManageRedirects;
import com.edgefromzero.content.redirect.application.RedirectActor;
import com.edgefromzero.content.redirect.application.RedirectAudit;
import com.edgefromzero.content.redirect.application.RedirectErrorCode;
import com.edgefromzero.content.redirect.application.RedirectStore;
import com.edgefromzero.content.redirect.domain.Redirect;
import com.edgefromzero.content.redirect.domain.RedirectPath;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-06: an Administrator ({@code REDIRECT_MANAGE}, which needs {@code mfa: true}) changes the frozen Slug of a Post.
 * The Post's update, the collapse of every Redirect that pointed to the old path, the new Redirect old → new, the audit
 * entries and the event {@code content.post.slug-changed} are one transaction. The Post's conditional update comes
 * first, so of two concurrent changes of one Post one wins and the other is {@code 409 POST_VERSION_CONFLICT}.
 */
@Service
public class PostSlugs {

    static final String SLUG_CHANGED = "post.slug-changed";

    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private final PostStore posts;
    private final RedirectStore redirects;
    private final RedirectAudit audit;
    private final TopicStore topics;
    private final MemberDirectory members;
    private final PostRevisionStore revisionStore;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public PostSlugs(
            PostStore posts,
            RedirectStore redirects,
            RedirectAudit audit,
            TopicStore topics,
            MemberDirectory members,
            PostRevisionStore revisionStore,
            OutboxPublisher outbox,
            Clock clock) {
        this.posts = posts;
        this.redirects = redirects;
        this.audit = audit;
        this.topics = topics;
        this.members = members;
        this.revisionStore = revisionStore;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Changes the Slug of the Post to {@code newSlug} with a Redirect from the old path. A Slug that is not frozen is
     * {@code 409 SLUG_NOT_FROZEN}; a Slug another Post holds {@code 409 SLUG_TAKEN}; a new path that already redirects
     * to this Post (a change back) {@code 409 REDIRECT_LOOP}, one that redirects elsewhere {@code 409 REDIRECT_EXISTS}.
     */
    @PreAuthorize("hasAuthority('REDIRECT_MANAGE')")
    @Transactional
    public PostView changePostSlug(RedirectActor actor, UUID postId, String newSlug, long version) {
        if (newSlug == null
                || newSlug.length() > Slugs.POST_MAX
                || !SLUG.matcher(newSlug).matches()) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED,
                    "newSlug must be lowercase letters and digits, words joined by single dashes, at most 80.");
        }
        var post = posts.findById(postId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
        if (post.version() != version) {
            throw versionConflict();
        }
        if (!post.slugFrozen()) {
            throw new BusinessException(
                    RedirectErrorCode.SLUG_NOT_FROZEN,
                    "The post was never published; its slug still follows the title.");
        }
        var oldSlug = post.slug();
        var oldPath = RedirectPath.ofSlug(oldSlug);
        var newPath = RedirectPath.ofSlug(newSlug);
        if (oldPath.equals(newPath)) {
            throw ManageRedirects.loop();
        }
        if (posts.slugTaken(newSlug, post.id())) {
            throw slugTaken();
        }
        var existing = redirects.findBySource(newPath);
        if (existing.isPresent()) {
            throw existing.get().to().equals(oldPath) ? ManageRedirects.loop() : ManageRedirects.exists();
        }
        var now = clock.instant();
        var by = actor.id().toString();
        post.changeSlug(newSlug, now);
        boolean written;
        try {
            written = posts.update(post, version, by);
        } catch (SlugTakenException taken) {
            throw slugTaken();
        }
        if (!written) {
            throw versionConflict();
        }
        post.stored();
        var rewritten = redirects.retargetAll(oldPath, newPath, by, now);
        var redirect = Redirect.create(Ids.newId(), oldPath, newPath, now);
        redirects.insert(redirect, by);
        outbox.publish(
                ContentModuleConfig.SCHEMA,
                PostEvents.SLUG_CHANGED,
                PostEvents.VERSION,
                new PostEvents.PostSlugChanged(post.id(), oldSlug, newSlug));
        audit.record(
                actor,
                SLUG_CHANGED,
                PostWorkflow.TARGET,
                post.id().toString(),
                Map.of("slug", oldSlug),
                Map.of("slug", newSlug, "redirectsRewritten", rewritten),
                now);
        audit.record(
                actor,
                RedirectAudit.CREATED,
                RedirectAudit.REDIRECT,
                redirect.id().toString(),
                null,
                Map.of("fromPath", oldPath.value(), "toPath", newPath.value()),
                now);
        return view(post);
    }

    private PostView view(Post post) {
        var postTopics = topics.topicsOf(List.of(post.id())).get(post.id());
        Map<UUID, MemberDirectory.Member> authors =
                post.authorId() == null ? Map.of() : members.find(Set.of(post.authorId()));
        var comment = post.status() == PostStatus.DRAFT
                ? revisionStore.newestSubmitComment(post.id()).orElse(null)
                : null;
        return PostViews.full(post, postTopics, authors, comment);
    }

    private static BusinessException slugTaken() {
        return new BusinessException(PostErrorCode.SLUG_TAKEN, "Another post holds this slug.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                PostErrorCode.POST_VERSION_CONFLICT, "The post changed since you opened it; reload it and try again.");
    }
}
