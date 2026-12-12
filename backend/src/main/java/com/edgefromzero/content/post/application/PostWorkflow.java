package com.edgefromzero.content.post.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.content.ContentModuleConfig;
import com.edgefromzero.content.post.domain.BodyImages;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostRejectedException;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.post.domain.PostTransitionException;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-02, the Publishing workflow: an Author submits their Post ({@code POST_SUBMIT}); an Administrator
 * ({@code POST_PUBLISH}) approves it now or at a time, sends it back with a Review comment, or unpublishes it; the job
 * {@code content.publish-scheduled} publishes Scheduled Posts. The transitions live in the {@link Post} aggregate. Each
 * transition is one conditional update on the version read, so of two concurrent changes one wins and the other is
 * {@code 409}; each is audited in its transaction, and publishing and unpublishing write their event to the outbox.
 */
@Service
public class PostWorkflow {

    static final String TARGET = "post";
    static final String SUBMITTED = "post.submitted";
    static final String SENT_BACK = "post.sent-back";
    static final String SCHEDULED = "post.scheduled";
    static final String PUBLISHED = "post.published";
    static final String UNPUBLISHED = "post.unpublished";
    /** The actor label of the job's audit entries. */
    static final String SYSTEM = "system";

    public static final int MAX_COMMENT = 1000;
    /** How many due Posts one run of the job publishes at most (CMS-02 section 3). */
    public static final int JOB_BATCH = 100;

    private final PostStore posts;
    private final TopicStore topics;
    private final MemberDirectory members;
    private final PostRevisionHook revisions;
    private final PostRevisionStore revisionStore;
    private final AuditRecorder audit;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public PostWorkflow(
            PostStore posts,
            TopicStore topics,
            MemberDirectory members,
            PostRevisionHook revisions,
            PostRevisionStore revisionStore,
            AuditRecorder audit,
            OutboxPublisher outbox,
            Clock clock) {
        this.posts = posts;
        this.topics = topics;
        this.members = members;
        this.revisions = revisions;
        this.revisionStore = revisionStore;
        this.audit = audit;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Draft or Unpublished to In review; an Author reaches only their own Post ({@code 404} otherwise). */
    @PreAuthorize("hasAuthority('POST_SUBMIT')")
    @Transactional
    public PostView submitPost(WorkflowActor actor, UUID postId) {
        var post = reachable(actor, postId);
        requireAlt(post);
        var before = post.status();
        var now = clock.instant();
        transition(() -> {
            post.submit(now);
            return null;
        });
        store(post, actor.id().toString());
        revisions.onSubmitted(post, actor.id());
        record(actor, SUBMITTED, post, before, Map.of(), now);
        return view(post);
    }

    /**
     * In review to Published ({@code publishAt} null: now) or to Scheduled ({@code publishAt} in the future, stored in
     * UTC; nothing is public yet).
     */
    @PreAuthorize("hasAuthority('POST_PUBLISH')")
    @Transactional
    public PostView approvePost(WorkflowActor actor, UUID postId, Instant publishAt) {
        var post = reachable(actor, postId);
        requireAlt(post);
        var before = post.status();
        var now = clock.instant();
        if (publishAt == null) {
            var first = transition(() -> post.approveNow(now));
            store(post, actor.id().toString());
            published(post, first);
            record(actor, PUBLISHED, post, before, Map.of("publishedAt", now.toString()), now);
        } else {
            transition(() -> {
                post.schedule(publishAt, now);
                return null;
            });
            store(post, actor.id().toString());
            record(actor, SCHEDULED, post, before, Map.of("scheduledAt", publishAt.toString()), now);
        }
        return view(post);
    }

    /**
     * In review or Scheduled back to Draft with a Review comment (1 to 1000 characters), stored on the newest
     * {@code SUBMIT} Revision by the revision hook (CMS-03) and kept in the audit entry's {@code after.comment}.
     */
    @PreAuthorize("hasAuthority('POST_PUBLISH')")
    @Transactional
    public PostView sendBackPost(WorkflowActor actor, UUID postId, String comment) {
        if (comment == null || comment.isBlank() || comment.length() > MAX_COMMENT) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "comment must have 1 to 1000 characters and not be blank.");
        }
        var post = reachable(actor, postId);
        var before = post.status();
        var now = clock.instant();
        transition(() -> {
            post.sendBack(now);
            return null;
        });
        store(post, actor.id().toString());
        revisions.onSentBack(post, actor.id(), comment);
        record(actor, SENT_BACK, post, before, Map.of("comment", comment), now);
        return view(post);
    }

    /** Published to Unpublished; the Post leaves every public answer. */
    @PreAuthorize("hasAuthority('POST_PUBLISH')")
    @Transactional
    public PostView unpublishPost(WorkflowActor actor, UUID postId) {
        var post = reachable(actor, postId);
        var before = post.status();
        var now = clock.instant();
        transition(() -> {
            post.unpublish(now);
            return null;
        });
        store(post, actor.id().toString());
        outbox.publish(
                ContentModuleConfig.SCHEMA,
                PostEvents.UNPUBLISHED,
                PostEvents.VERSION,
                new PostEvents.PostUnpublished(post.id()));
        record(actor, UNPUBLISHED, post, before, Map.of(), now);
        return view(post);
    }

    /** The job's first step: the ids of due Scheduled Posts, at most {@link #JOB_BATCH}. */
    @Transactional(readOnly = true)
    public List<UUID> dueScheduledPosts() {
        return posts.dueScheduled(clock.instant(), JOB_BATCH);
    }

    /**
     * The job publishes one due Scheduled Post in its own transaction, with the effects of approve now and the actor
     * {@code system}. False when the Post is no longer Scheduled, not yet due, or changed concurrently: a second run
     * publishes nothing twice.
     */
    @Transactional
    public boolean publishScheduledPost(UUID postId) {
        var now = clock.instant();
        var post = posts.findById(postId).orElse(null);
        if (post == null
                || post.status() != PostStatus.SCHEDULED
                || post.scheduledAt().isAfter(now)) {
            return false;
        }
        var version = post.version();
        var first = post.publishScheduled(now);
        if (!posts.updateStatus(post, version, SYSTEM)) {
            return false;
        }
        post.stored();
        published(post, first);
        audit.record(
                ContentModuleConfig.SCHEMA,
                new AuditEntry(
                        null,
                        SYSTEM,
                        PUBLISHED,
                        TARGET,
                        post.id().toString(),
                        null,
                        Map.of("status", PostStatus.SCHEDULED.name()),
                        after(post, Map.of("publishedAt", now.toString())),
                        now));
        return true;
    }

    /** CMS-07: every image of the body needs alt text before review and publication (the Cover's is checked on save). */
    private static void requireAlt(Post post) {
        if (BodyImages.altMissing(post.body().html())) {
            throw ManagePosts.altMissing();
        }
    }

    private void published(Post post, boolean firstPublication) {
        outbox.publish(
                ContentModuleConfig.SCHEMA,
                PostEvents.PUBLISHED,
                PostEvents.VERSION,
                new PostEvents.PostPublished(post.id(), post.slug(), firstPublication, post.publishedAt()));
    }

    /** The domain's refusals as business errors: a wrong status is {@code 409}, a broken field {@code 400}. */
    private static <T> T transition(Supplier<T> change) {
        try {
            return change.get();
        } catch (PostTransitionException invalid) {
            throw new BusinessException(PostErrorCode.POST_TRANSITION_INVALID, invalid.getMessage());
        } catch (PostRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    /** One conditional update on the version read; a concurrent change that won is {@code 409}. */
    private void store(Post post, String actor) {
        if (!posts.updateStatus(post, post.version(), actor)) {
            throw new BusinessException(
                    PostErrorCode.POST_VERSION_CONFLICT,
                    "The post changed since you opened it; reload it and try again.");
        }
        post.stored();
    }

    private void record(
            WorkflowActor actor, String action, Post post, PostStatus before, Map<String, Object> extra, Instant at) {
        audit.record(
                ContentModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        label(actor.id()),
                        action,
                        TARGET,
                        post.id().toString(),
                        actor.ip(),
                        Map.of("status", before.name()),
                        after(post, extra),
                        at));
    }

    private static Map<String, Object> after(Post post, Map<String, Object> extra) {
        var after = new LinkedHashMap<String, Object>();
        after.put("status", post.status().name());
        after.putAll(extra);
        return after;
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(UUID actorId) {
        var member = members.find(Set.of(actorId)).get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private Post reachable(WorkflowActor actor, UUID postId) {
        return posts.findById(postId)
                .filter(post -> post.reachableBy(actor.id(), actor.seesAll()))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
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
}
