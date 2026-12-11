package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.antispam.application.PostKind;
import com.edgefromzero.forum.antispam.application.PostSignals;
import com.edgefromzero.forum.antispam.application.PostingGuard;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.WhoCanStart;
import com.edgefromzero.forum.history.application.EditHistory;
import com.edgefromzero.forum.mention.application.LinkedBody;
import com.edgefromzero.forum.mention.application.MentionedPost;
import com.edgefromzero.forum.mention.application.Mentions;
import com.edgefromzero.forum.readtracking.application.ReadTracking;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.tag.application.ThreadTags;
import com.edgefromzero.forum.thread.domain.EditWindowClosedException;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadRejectedException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-03: a Member who may write ({@code FORUM_PARTICIPATE}, no active Mute) starts a Thread and edits it within 24 hours;
 * a holder of {@code FORUM_MODERATE} edits any Thread, and an edit of another member's Thread writes the audit entry
 * {@code thread.edited}. The body goes through the FORUM policy of the HTML sanitizer on every write, then the Mention
 * step (FRM-05: profile links, {@code forum.mentions}, {@code forum.member.mentioned}). A new Thread makes its author
 * Watching through Auto-watch (FRM-10) in the same transaction. Setting the Tags (FRM-02, at most 3) is part of a start
 * and of an edit, under the same rights. FRM-14: a new Thread passes the anti-spam checks ({@link PostingGuard}) and may
 * wait for approval: it then records no Mention, watches nothing and sets no Read position until a Moderator approves
 * it ({@code PendingPosts}); a filled honeypot is answered as a success with nothing stored; an edit keeps the media
 * limits.
 */
@Service
public class ManageThreads {

    static final String TARGET = "thread";
    static final String EDITED = "thread.edited";

    private final ThreadStore threads;
    private final CategoryStore categories;
    private final ForumWriters writers;
    private final ThreadTags tags;
    private final HtmlSanitizer sanitizer;
    private final AcceptedAnswerViews views;
    private final AuditRecorder audit;
    private final Subscriptions subscriptions;
    private final Mentions mentions;
    private final ReadTracking reads;
    private final EditHistory history;
    private final PostingGuard guard;
    private final Clock clock;

    public ManageThreads(
            ThreadStore threads,
            CategoryStore categories,
            ForumWriters writers,
            ThreadTags tags,
            HtmlSanitizer sanitizer,
            AcceptedAnswerViews views,
            AuditRecorder audit,
            Subscriptions subscriptions,
            Mentions mentions,
            ReadTracking reads,
            EditHistory history,
            PostingGuard guard,
            Clock clock) {
        this.threads = threads;
        this.categories = categories;
        this.writers = writers;
        this.tags = tags;
        this.sanitizer = sanitizer;
        this.views = views;
        this.audit = audit;
        this.subscriptions = subscriptions;
        this.mentions = mentions;
        this.reads = reads;
        this.history = history;
        this.guard = guard;
        this.clock = clock;
    }

    /**
     * A new visible Thread in {@code categoryId}, numbered from {@code forum.thread_number_seq}. A Category that only staff
     * may start in answers {@code 403 CATEGORY_STAFF_ONLY} to a Member without {@code FORUM_MODERATE}. {@code tagIds}
     * (null or empty for none) holding more than 3 ids, a repeated or an unknown one is {@code 400 VALIDATION_FAILED}, and
     * no Thread is saved. The author's Read position starts at 0 (FRM-15).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public StartedThread startThread(
            ForumActor actor, UUID categoryId, String title, String bodyHtml, List<UUID> tagIds) {
        return startThread(actor, categoryId, title, bodyHtml, tagIds, PostSignals.NONE);
    }

    /**
     * As {@link #startThread(ForumActor, UUID, String, String, List)} with the composer's bot signals (FRM-14): a filled
     * honeypot answers a plausible new Thread and stores nothing; otherwise the captcha and the trust level's limits are
     * checked before anything is stored, and a trust-level-0 Thread with a link waits for a Moderator
     * ({@code pending}).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public StartedThread startThread(
            ForumActor actor, UUID categoryId, String title, String bodyHtml, List<UUID> tagIds, PostSignals signals) {
        var body = body(bodyHtml);
        var content = content(title, body);
        var selection = tags.select(tagIds);
        var writer = writers.checkMayWrite(actor.id());
        var category = categories
                .findById(categoryId)
                .orElseThrow(() -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND, "Category not found."));
        if (category.details().whoCanStart() == WhoCanStart.STAFF && !actor.moderator()) {
            throw new BusinessException(
                    ThreadErrorCode.CATEGORY_STAFF_ONLY, "Only staff can start threads in this category.");
        }
        tags.requireKnown(selection);
        if (signals.honeypotFilled()) {
            return new StartedThread(threads.nextNumber(), content.slug(), false);
        }
        var pending = guard.checkNewPost(actor, writer, PostKind.THREAD, content.bodyHtml(), signals.captchaToken());
        var thread =
                Thread.start(Ids.newId(), threads.nextNumber(), category.id(), actor.id(), content, clock.instant());
        if (pending) {
            thread.holdForApproval();
        }
        threads.insert(thread, actor.id().toString());
        if (!selection.isEmpty()) {
            tags.attach(thread.id(), selection, thread.createdAt());
        }
        if (pending) {
            return new StartedThread(thread.number(), thread.slug(), true);
        }
        subscriptions.autoWatch(actor.id(), thread.id());
        mentions.record(MentionedPost.firstPost(thread.id(), category.id(), actor.id()), body.linkedIds());
        reads.threadStarted(actor.id(), thread.id(), thread.createdAt());
        return new StartedThread(thread.number(), thread.slug(), false);
    }

    /**
     * Replaces the title and first post when {@code version} is the stored one ({@code 409 CONFLICT} otherwise). The
     * author edits while the window is open ({@code 409 EDIT_WINDOW_CLOSED} after), a moderator always; anyone else
     * gets {@code 404 THREAD_NOT_FOUND}, as for an unknown Thread. {@code tagIds} replaces the Tags when not null (empty
     * removes them all) and keeps them when null; its rules are the start's. An edit more than five minutes after
     * creation keeps the replaced version as a revision and sets the "edited" marker (FRM-09).
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ThreadView editThread(
            ForumActor actor, long number, long version, String title, String bodyHtml, List<UUID> tagIds) {
        var body = body(bodyHtml);
        var content = content(title, body);
        var selection = tagIds == null ? null : tags.select(tagIds);
        var writer = writers.checkMayWrite(actor.id());
        var thread = threads.findByNumber(number).orElseThrow(ManageThreads::notFound);
        var now = clock.instant();
        Thread.EditRight right;
        try {
            right = thread.editRight(actor.id(), actor.moderator(), now).orElseThrow(ManageThreads::notFound);
        } catch (EditWindowClosedException closed) {
            throw new BusinessException(ThreadErrorCode.EDIT_WINDOW_CLOSED, "The 24-hour edit window is closed.");
        }
        if (thread.version() != version) {
            throw versionConflict();
        }
        if (selection != null) {
            tags.requireKnown(selection);
        }
        guard.checkEdit(actor, writer, content.bodyHtml());
        var replaced = thread.content();
        var keep = thread.edit(content, now);
        if (!threads.update(thread, version, actor.id().toString())) {
            throw versionConflict();
        }
        thread.stored();
        if (selection != null) {
            tags.attach(thread.id(), selection, now);
        }
        if (!thread.pending()) {
            // FRM-14: a pending Thread's Mentions are recorded when a Moderator approves it.
            mentions.record(
                    MentionedPost.firstPost(thread.id(), thread.categoryId(), thread.authorId()), body.linkedIds());
        }
        if (keep) {
            history.keepFirstPost(thread.id(), replaced.title(), replaced.bodyHtml(), actor.id(), now);
        }
        if (right == Thread.EditRight.MODERATOR) {
            audit.record(
                    ForumModuleConfig.SCHEMA,
                    new AuditEntry(
                            actor.id(),
                            writer.handle(),
                            EDITED,
                            TARGET,
                            thread.id().toString(),
                            actor.ip(),
                            null,
                            Map.of("number", thread.number()),
                            now));
        }
        var category = categories.findById(thread.categoryId()).orElseThrow();
        return views.full(thread, category, actor.id());
    }

    private LinkedBody body(String bodyHtml) {
        return mentions.link(sanitizer.sanitize(bodyHtml, SanitizerPolicy.FORUM));
    }

    private ThreadContent content(String title, LinkedBody body) {
        try {
            return ThreadContent.of(title, body.html(), body.text());
        } catch (ThreadRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    private static BusinessException notFound() {
        return new BusinessException(ThreadErrorCode.THREAD_NOT_FOUND, "Thread not found.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The thread changed since you opened it; reload it and edit again.");
    }
}
