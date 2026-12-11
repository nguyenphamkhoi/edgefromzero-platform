package com.edgefromzero.forum.discussion.application;

import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.SystemKey;
import com.edgefromzero.forum.discussion.domain.DiscussionPost;
import com.edgefromzero.forum.moderation.application.ForumModeration;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-08: the Discussion thread of every published blog post (Phase 2 decisions 18 and 39), driven by the subscriber
 * {@code forum.post-discussion} in the system context, so no permission check. The post's title and excerpt are read
 * through {@code PostDirectory}, never from the event; a post that is no longer Published when its event arrives gets
 * nothing (its later event decides). Each method joins the subscriber's transaction with its inbox row.
 *
 * <ul>
 *   <li>Published: creates one visible system Thread ({@code author_id} NULL) in "Blog discussions" and makes the post's
 *       author Watching; for a post that already has its thread, unlocks it and points its link at the current slug.
 *   <li>Unpublished: locks the thread through FRM-08's lock (audit {@code thread.locked}, actor {@code system}).
 *   <li>Slug changed: rewrites the first post's link; no "edited" marker, and a replay changes nothing.
 * </ul>
 */
@Service
public class PostDiscussions {

    /** The value of {@code created_by} and {@code updated_by} for the subscriber's writes. */
    static final String SYSTEM = "system";

    private final ThreadStore threads;
    private final CategoryStore categories;
    private final PostDirectory posts;
    private final HtmlSanitizer sanitizer;
    private final ForumModeration moderation;
    private final Subscriptions subscriptions;
    private final Clock clock;

    public PostDiscussions(
            ThreadStore threads,
            CategoryStore categories,
            PostDirectory posts,
            HtmlSanitizer sanitizer,
            ForumModeration moderation,
            Subscriptions subscriptions,
            Clock clock) {
        this.threads = threads;
        this.categories = categories;
        this.posts = posts;
        this.sanitizer = sanitizer;
        this.moderation = moderation;
        this.subscriptions = subscriptions;
        this.clock = clock;
    }

    /**
     * {@code content.post.published}: creates the thread once per post ({@code threads_post_uq}; a delivery that loses
     * the race reads the winner's row), or reopens the existing one. A missing "Blog discussions" Category is an
     * {@link IllegalStateException}, so the event ends as a dead letter, never as a silent skip.
     */
    @Transactional
    public void postPublished(UUID postId) {
        var post = published(postId);
        if (post.isEmpty()) {
            return;
        }
        var slug = post.get().slug();
        var existing = threads.lockByPostId(postId);
        if (existing.isPresent()) {
            reopen(existing.get(), slug);
            return;
        }
        var category = categories.systemCategory(SystemKey.BLOG_DISCUSSIONS);
        var body = sanitizer.sanitize(DiscussionPost.firstPostHtml(post.get().excerpt(), slug), SanitizerPolicy.FORUM);
        var content = ThreadContent.discussion(post.get().title(), body.html(), body.text());
        var thread = Thread.startDiscussion(
                Ids.newId(), threads.nextNumber(), category.id(), postId, content, clock.instant());
        if (!threads.insertDiscussion(thread, SYSTEM)) {
            threads.lockByPostId(postId).ifPresent(winner -> reopen(winner, slug));
            return;
        }
        var authorId = post.get().authorId();
        if (authorId != null) {
            subscriptions.watch(authorId, thread.id());
        }
    }

    /**
     * {@code content.post.unpublished}: locks the thread, unless the post is Published again by now (its own event then
     * keeps the thread open). No thread yet: nothing to lock.
     */
    @Transactional
    public void postUnpublished(UUID postId) {
        if (published(postId).isPresent()) {
            return;
        }
        threads.lockByPostId(postId).ifPresent(thread -> moderation.lock(thread.id(), true, ModerationActor.system()));
    }

    /** {@code content.post.slug-changed}: points the first post's link at {@code newSlug}; no thread yet, nothing. */
    @Transactional
    public void postSlugChanged(UUID postId, String newSlug) {
        threads.lockByPostId(postId).ifPresent(thread -> relink(thread, newSlug));
    }

    private Optional<PostDirectory.PublishedPost> published(UUID postId) {
        return Optional.ofNullable(posts.findPublishedByIds(Set.of(postId)).get(postId));
    }

    /** A later publication: the link follows the current slug and the thread takes Replies again. */
    private void reopen(Thread thread, String slug) {
        relink(thread, slug);
        moderation.lock(thread.id(), false, ModerationActor.system());
    }

    private void relink(Thread thread, String slug) {
        var html = DiscussionPost.relinked(thread.content().bodyHtml(), slug);
        if (html.isEmpty()) {
            return;
        }
        var body = sanitizer.sanitize(html.get(), SanitizerPolicy.FORUM);
        var version = thread.version();
        thread.rewriteFirstPost(body.html(), body.text(), clock.instant());
        if (!threads.update(thread, version, SYSTEM)) {
            throw new IllegalStateException("Discussion thread " + thread.number() + " changed under its row lock");
        }
    }
}
