package com.edgefromzero.forum.antispam.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.SanitizedHtml;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.mention.application.MentionedPost;
import com.edgefromzero.forum.mention.application.Mentions;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.reply.application.ReplyEvents;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.subscription.application.RecipientPicker;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.ThreadStatus;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-14: a Moderator approves or rejects a Thread or Reply that waits for approval (a trust-level-0 post with a link).
 * Approval is one conditional {@code UPDATE … WHERE status = 'PENDING_APPROVAL'}: a Reply's Thread is locked first, its
 * reply count and last activity are taken again, and {@code forum.reply.created} is published with the watchers computed
 * now (Phase 2 decision 53); a Thread's last activity becomes the approval. Approval also runs what posting would have
 * run, deferred while the post waited: the author's Auto-watch (FRM-10), the Mention step on the stored body with
 * {@code forum.member.mentioned} (FRM-05; the mentioned Members leave the Reply's watcher list) and the author's Read
 * position (FRM-15). Rejection soft-deletes the post. Both write an audit entry; a post that no longer waits answers
 * {@code 409 NOT_PENDING}, an unknown one {@code 404 NOT_FOUND}.
 */
@Service
public class PendingPosts {

    static final String THREAD_APPROVED = "thread.approved";
    static final String REPLY_APPROVED = "reply.approved";
    static final String THREAD_REJECTED = "thread.rejected";
    static final String REPLY_REJECTED = "reply.rejected";
    private static final String PENDING = "PENDING_APPROVAL";
    private static final String SYSTEM = "system";

    private final PostingStore posts;
    private final ThreadStore threads;
    private final ReplyStore replies;
    private final RecipientPicker recipients;
    private final Subscriptions subscriptions;
    private final Mentions mentions;
    private final ReadTracking reads;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final MemberDirectory members;
    private final Clock clock;

    public PendingPosts(
            PostingStore posts,
            ThreadStore threads,
            ReplyStore replies,
            RecipientPicker recipients,
            Subscriptions subscriptions,
            Mentions mentions,
            ReadTracking reads,
            OutboxPublisher outbox,
            AuditRecorder audit,
            MemberDirectory members,
            Clock clock) {
        this.posts = posts;
        this.threads = threads;
        this.replies = replies;
        this.recipients = recipients;
        this.subscriptions = subscriptions;
        this.mentions = mentions;
        this.reads = reads;
        this.outbox = outbox;
        this.audit = audit;
        this.members = members;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public void approvePendingPost(ModerationActor actor, PostKind kind, UUID id) {
        var post = found(kind, id);
        var now = clock.instant();
        var rowActor = rowActor(actor);
        if (kind == PostKind.THREAD) {
            if (!post.pending() || !posts.approve(kind, id, now, rowActor)) {
                throw notPending();
            }
            threads.lockById(id).ifPresent(thread -> {
                var authorId = thread.authorId();
                if (authorId != null) {
                    subscriptions.autoWatch(authorId, thread.id());
                    var content = thread.content();
                    mentions.record(
                            MentionedPost.firstPost(thread.id(), thread.categoryId(), authorId),
                            linkedIds(content.bodyHtml(), content.bodyText()));
                    reads.threadStarted(authorId, thread.id(), now);
                }
            });
            record(actor, THREAD_APPROVED, "thread", id, Map.of("status", "VISIBLE"));
            return;
        }
        var thread = threads.lockById(post.threadId()).orElse(null);
        if (!post.pending() || !posts.approve(kind, id, now, rowActor)) {
            throw notPending();
        }
        var authorId = post.authorId();
        if (thread != null) {
            thread.repliesChanged(replies.countShown(thread.id()), now);
            threads.updateReplies(thread);
            if (authorId != null) {
                subscriptions.autoWatch(authorId, thread.id());
                reads.replyPosted(authorId, thread.id(), post.replyNumber(), now);
            }
            if (thread.activity().status() == ThreadStatus.VISIBLE) {
                Set<UUID> mentioned = Set.of();
                var reply = replies.findById(id).orElse(null);
                if (reply != null && authorId != null) {
                    mentioned = mentions.record(
                            MentionedPost.reply(thread.id(), thread.categoryId(), id, post.replyNumber(), authorId),
                            linkedIds(reply.body().html(), reply.body().text()));
                }
                var watchers = recipients.recipientsOf(thread.id(), thread.categoryId(), post.authorId(), mentioned);
                outbox.publish(
                        ForumModuleConfig.SCHEMA,
                        ReplyEvents.CREATED,
                        ReplyEvents.VERSION,
                        new ReplyEvents.ReplyCreated(thread.id(), id, post.replyNumber(), post.authorId(), watchers));
            }
        }
        record(actor, REPLY_APPROVED, "reply", id, Map.of("status", "VISIBLE"));
    }

    @PreAuthorize("hasAuthority('FORUM_MODERATE')")
    @Transactional
    public void rejectPendingPost(ModerationActor actor, PostKind kind, UUID id) {
        var post = found(kind, id);
        if (!post.pending() || !posts.reject(kind, id, clock.instant(), rowActor(actor))) {
            throw notPending();
        }
        if (kind == PostKind.THREAD) {
            record(actor, THREAD_REJECTED, "thread", id, Map.of("deleted", true));
        } else {
            record(actor, REPLY_REJECTED, "reply", id, Map.of("deleted", true));
        }
    }

    /** The Members linked in a stored body, looked up again now (the Mention step of FRM-05, decision 53). */
    private List<UUID> linkedIds(String html, String text) {
        return mentions.link(new SanitizedHtml(html, text)).linkedIds();
    }

    private PostingStore.PostState found(PostKind kind, UUID id) {
        return posts.find(kind, id)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
    }

    private void record(ModerationActor actor, String action, String targetType, UUID id, Map<String, Object> after) {
        audit.record(
                ForumModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        label(actor),
                        action,
                        targetType,
                        id.toString(),
                        actor.ip(),
                        Map.of("status", PENDING),
                        after,
                        clock.instant()));
    }

    private String label(ModerationActor actor) {
        if (actor.isSystem()) {
            return SYSTEM;
        }
        var member = members.find(Set.of(actor.id())).get(actor.id());
        return member == null ? actor.id().toString() : member.handle();
    }

    private static String rowActor(ModerationActor actor) {
        return actor.isSystem() ? SYSTEM : actor.id().toString();
    }

    private static BusinessException notPending() {
        return new BusinessException(AntiSpamErrorCode.NOT_PENDING, "This post no longer waits for approval.");
    }
}
