package com.edgefromzero.forum.reply.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.antispam.application.PostKind;
import com.edgefromzero.forum.antispam.application.PostSignals;
import com.edgefromzero.forum.antispam.application.PostingGuard;
import com.edgefromzero.forum.history.application.EditHistory;
import com.edgefromzero.forum.mention.application.LinkedBody;
import com.edgefromzero.forum.mention.application.MentionedPost;
import com.edgefromzero.forum.mention.application.Mentions;
import com.edgefromzero.forum.reaction.application.PostReactions;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.reply.domain.ReplyRejectedException;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import com.edgefromzero.forum.subscription.application.RecipientPicker;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.thread.application.ForumActor;
import com.edgefromzero.forum.thread.application.ForumWriters;
import com.edgefromzero.forum.thread.application.ThreadErrorCode;
import com.edgefromzero.forum.thread.application.ThreadStore;
import com.edgefromzero.forum.thread.domain.EditWindowClosedException;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-04: a Member who may write ({@code FORUM_PARTICIPATE}, no active Mute) replies to a visible Thread or to one of its
 * Replies, edits their Reply within 24 hours (a holder of {@code FORUM_MODERATE} always, audit {@code reply.edited} for
 * another member's) and deletes it. A Reply's number and the Thread's reply count are taken under the Thread's row lock;
 * a new Reply publishes {@code forum.reply.created} in the same transaction. FRM-10: the new Reply makes its author
 * Watching through Auto-watch, and the event names the Thread's watchers ({@link RecipientPicker}). FRM-05: every body
 * goes through the Mention step after sanitizing; the Members a new Reply mentions leave the watcher list. FRM-14: a new
 * Reply passes the anti-spam checks ({@link PostingGuard}); one that waits for approval changes no count, records no
 * Mention, watches nothing, moves no Read position and publishes nothing until a Moderator approves it
 * ({@code PendingPosts}); a filled honeypot is answered as a success with nothing stored; an edit keeps the media
 * limits.
 */
@Service
public class ManageReplies {

    static final String TARGET = "reply";
    static final String EDITED = "reply.edited";

    private final ReplyStore replies;
    private final ThreadStore threads;
    private final ForumWriters writers;
    private final HtmlSanitizer sanitizer;
    private final MemberDirectory members;
    private final OutboxPublisher outbox;
    private final AuditRecorder audit;
    private final Subscriptions subscriptions;
    private final RecipientPicker recipients;
    private final PostReactions reactions;
    private final Mentions mentions;
    private final ReadTracking reads;
    private final EditHistory history;
    private final PostingGuard guard;
    private final Clock clock;

    public ManageReplies(
            ReplyStore replies,
            ThreadStore threads,
            ForumWriters writers,
            HtmlSanitizer sanitizer,
            MemberDirectory members,
            OutboxPublisher outbox,
            AuditRecorder audit,
            Subscriptions subscriptions,
            RecipientPicker recipients,
            PostReactions reactions,
            Mentions mentions,
            ReadTracking reads,
            EditHistory history,
            PostingGuard guard,
            Clock clock) {
        this.replies = replies;
        this.threads = threads;
        this.writers = writers;
        this.sanitizer = sanitizer;
        this.members = members;
        this.outbox = outbox;
        this.audit = audit;
        this.subscriptions = subscriptions;
        this.recipients = recipients;
        this.reactions = reactions;
        this.mentions = mentions;
        this.reads = reads;
        this.history = history;
        this.guard = guard;
        this.clock = clock;
    }

    /**
     * A new Reply to the Thread, or to its Reply {@code replyToNumber} when given. A locked Thread answers
     * {@code 409 THREAD_LOCKED} to a caller without {@code FORUM_MODERATE}; an answered Reply that is unknown, deleted,
     * hidden or of another Thread answers {@code 404 REPLY_NOT_FOUND}. The author's Read position moves to the new Reply
     * when they had read every earlier one (FRM-15).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ReplyView postReply(ForumActor actor, long threadNumber, String bodyHtml, Integer replyToNumber) {
        return postReply(actor, threadNumber, bodyHtml, replyToNumber, PostSignals.NONE);
    }

    /**
     * As {@link #postReply(ForumActor, long, String, Integer)} with the composer's bot signals (FRM-14): a filled honeypot
     * answers a plausible new Reply and stores nothing; otherwise the captcha and the trust level's limits are checked
     * before anything is stored, and a trust-level-0 Reply with a link waits for a Moderator ({@code pending}).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ReplyView postReply(
            ForumActor actor, long threadNumber, String bodyHtml, Integer replyToNumber, PostSignals signals) {
        var linked = linked(bodyHtml);
        var body = body(linked);
        var writer = writers.checkMayWrite(actor.id());
        if (signals.honeypotFilled()) {
            var shown = threads.findVisibleByNumber(threadNumber).orElseThrow(ManageReplies::threadNotFound);
            var decoy = new Reply(
                    Ids.newId(),
                    shown.id(),
                    replies.nextNumber(shown.id()),
                    actor.id(),
                    null,
                    replyToNumber,
                    body,
                    ReplyStatus.VISIBLE,
                    clock.instant(),
                    clock.instant(),
                    null,
                    null,
                    0);
            return ReplyViews.view(decoy, Map.of(writer.id(), writer));
        }
        var pending = guard.checkNewPost(actor, writer, PostKind.REPLY, body.html(), signals.captchaToken());
        var thread = threads.lockVisibleByNumber(threadNumber).orElseThrow(ManageReplies::threadNotFound);
        if (thread.activity().locked() && !actor.moderator()) {
            throw new BusinessException(ReplyErrorCode.THREAD_LOCKED, "This thread is locked.");
        }
        Reply replyTo = null;
        if (replyToNumber != null) {
            replyTo = replies.findByNumber(thread.id(), replyToNumber)
                    .filter(Reply::answerable)
                    .orElseThrow(ManageReplies::replyNotFound);
        }
        var now = clock.instant();
        var reply =
                Reply.post(Ids.newId(), thread.id(), replies.nextNumber(thread.id()), actor.id(), replyTo, body, now);
        if (pending) {
            reply.holdForApproval();
        }
        replies.insert(reply, actor.id().toString());
        if (pending) {
            return ReplyViews.view(reply, Map.of(writer.id(), writer));
        }
        recount(thread, now);
        subscriptions.autoWatch(actor.id(), thread.id());
        var mentioned = mentions.record(
                MentionedPost.reply(thread.id(), thread.categoryId(), reply.id(), reply.number(), actor.id()),
                linked.linkedIds());
        var watchers = recipients.recipientsOf(thread.id(), thread.categoryId(), actor.id(), mentioned);
        reads.replyPosted(actor.id(), thread.id(), reply.number(), now);
        outbox.publish(
                ForumModuleConfig.SCHEMA,
                ReplyEvents.CREATED,
                ReplyEvents.VERSION,
                new ReplyEvents.ReplyCreated(thread.id(), reply.id(), reply.number(), actor.id(), watchers));
        return ReplyViews.view(reply, Map.of(writer.id(), writer));
    }

    /**
     * Replaces the body when {@code version} is the stored one ({@code 409 CONFLICT} otherwise). The author edits while
     * the window is open ({@code 409 EDIT_WINDOW_CLOSED} after), a moderator always; anyone else, and every caller for a
     * deleted Reply, gets {@code 404 REPLY_NOT_FOUND}. An edit more than five minutes after creation keeps the replaced
     * body as a revision and sets the "edited" marker (FRM-09).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ReplyView editReply(ForumActor actor, long threadNumber, int replyNumber, long version, String bodyHtml) {
        var linked = linked(bodyHtml);
        var body = body(linked);
        var writer = writers.checkMayWrite(actor.id());
        var thread = threads.findVisibleByNumber(threadNumber).orElseThrow(ManageReplies::threadNotFound);
        var reply = shown(thread, replyNumber);
        var now = clock.instant();
        Reply.EditRight right;
        try {
            right = reply.editRight(actor.id(), actor.moderator(), now).orElseThrow(ManageReplies::replyNotFound);
        } catch (EditWindowClosedException closed) {
            throw new BusinessException(ThreadErrorCode.EDIT_WINDOW_CLOSED, "The 24-hour edit window is closed.");
        }
        if (reply.version() != version) {
            throw versionConflict();
        }
        guard.checkEdit(actor, writer, body.html());
        var replaced = reply.body();
        var keep = reply.edit(body, now);
        if (!replies.update(reply, version, actor.id().toString())) {
            throw versionConflict();
        }
        reply.stored();
        mentions.record(
                MentionedPost.reply(thread.id(), thread.categoryId(), reply.id(), reply.number(), reply.authorId()),
                linked.linkedIds());
        var reacted = reactions.ofReplies(List.of(reply.id()), actor.id());
        if (keep) {
            history.keepReply(thread.id(), reply.id(), replaced.html(), actor.id(), now);
        }
        if (right == Reply.EditRight.MODERATOR) {
            audit.record(
                    ForumModuleConfig.SCHEMA,
                    new AuditEntry(
                            actor.id(),
                            writer.handle(),
                            EDITED,
                            TARGET,
                            reply.id().toString(),
                            actor.ip(),
                            null,
                            Map.of("threadNumber", thread.number(), "replyNumber", reply.number()),
                            now));
            return ReplyViews.view(reply, members.find(Set.of(reply.authorId())), reacted);
        }
        return ReplyViews.view(reply, Map.of(writer.id(), writer), reacted);
    }

    /**
     * The author deletes their Reply: soft, the number stays and the body goes; the reply count is taken again and an
     * accepted answer on it is forgotten (FRM-03's {@code clearAcceptedAnswer}, decision 46), and its revisions are
     * deleted (FRM-09). Another member's or an
     * already deleted Reply is {@code 404 REPLY_NOT_FOUND}. No Mute check and no time limit: deleting is always the
     * author's own (FRM-04 §2 lists no other error).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public void deleteOwnReply(ForumActor actor, long threadNumber, int replyNumber) {
        var thread = threads.lockVisibleByNumber(threadNumber).orElseThrow(ManageReplies::threadNotFound);
        var reply = shown(thread, replyNumber);
        var now = clock.instant();
        if (!reply.deleteBy(actor.id(), now)
                || !replies.markDeleted(reply, actor.id().toString())) {
            throw replyNotFound();
        }
        history.forgetReply(reply.id());
        thread.clearAcceptedAnswer(reply.id());
        recount(thread, thread.activity().lastReplyAt());
    }

    /** A visible Reply of the Thread, deleted ones included (the domain refuses them with the right answer). */
    private Reply shown(Thread thread, int replyNumber) {
        return replies.findByNumber(thread.id(), replyNumber)
                .filter(reply -> reply.status() == ReplyStatus.VISIBLE)
                .orElseThrow(ManageReplies::replyNotFound);
    }

    private void recount(Thread thread, Instant lastReplyAt) {
        thread.repliesChanged(replies.countShown(thread.id()), lastReplyAt);
        threads.updateReplies(thread);
    }

    private LinkedBody linked(String bodyHtml) {
        return mentions.link(sanitizer.sanitize(bodyHtml, SanitizerPolicy.FORUM));
    }

    private static ReplyBody body(LinkedBody linked) {
        try {
            return ReplyBody.of(linked.html(), linked.text());
        } catch (ReplyRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    private static BusinessException threadNotFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }

    private static BusinessException replyNotFound() {
        return new BusinessException(ReplyErrorCode.REPLY_NOT_FOUND, "Reply not found.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The reply changed since you opened it; reload it and edit again.");
    }
}
