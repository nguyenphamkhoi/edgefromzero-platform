package com.edgefromzero.forum.thread.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.category.application.CategoryErrorCode;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.WhoCanStart;
import com.edgefromzero.forum.subscription.application.Subscriptions;
import com.edgefromzero.forum.thread.domain.EditWindowClosedException;
import com.edgefromzero.forum.thread.domain.Thread;
import com.edgefromzero.forum.thread.domain.ThreadContent;
import com.edgefromzero.forum.thread.domain.ThreadRejectedException;
import com.edgefromzero.identity.facade.MemberDirectory;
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
 * {@code thread.edited}. The body goes through the FORUM policy of the HTML sanitizer on every write. No event. A new
 * Thread makes its author Watching through Auto-watch (FRM-10) in the same transaction.
 */
@Service
public class ManageThreads {

    static final String TARGET = "thread";
    static final String EDITED = "thread.edited";

    private final ThreadStore threads;
    private final CategoryStore categories;
    private final ForumWriters writers;
    private final HtmlSanitizer sanitizer;
    private final MemberDirectory members;
    private final AuditRecorder audit;
    private final Subscriptions subscriptions;
    private final Clock clock;

    public ManageThreads(
            ThreadStore threads,
            CategoryStore categories,
            ForumWriters writers,
            HtmlSanitizer sanitizer,
            MemberDirectory members,
            AuditRecorder audit,
            Subscriptions subscriptions,
            Clock clock) {
        this.threads = threads;
        this.categories = categories;
        this.writers = writers;
        this.sanitizer = sanitizer;
        this.members = members;
        this.audit = audit;
        this.subscriptions = subscriptions;
        this.clock = clock;
    }

    /**
     * A new visible Thread in {@code categoryId}, numbered from {@code forum.thread_number_seq}. A Category that only staff
     * may start in answers {@code 403 CATEGORY_STAFF_ONLY} to a Member without {@code FORUM_MODERATE}.
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public StartedThread startThread(ForumActor actor, UUID categoryId, String title, String bodyHtml) {
        var content = content(title, bodyHtml);
        writers.checkMayWrite(actor.id());
        var category = categories
                .findById(categoryId)
                .orElseThrow(() -> new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND, "Category not found."));
        if (category.details().whoCanStart() == WhoCanStart.STAFF && !actor.moderator()) {
            throw new BusinessException(
                    ThreadErrorCode.CATEGORY_STAFF_ONLY, "Only staff can start threads in this category.");
        }
        var thread =
                Thread.start(Ids.newId(), threads.nextNumber(), category.id(), actor.id(), content, clock.instant());
        threads.insert(thread, actor.id().toString());
        subscriptions.autoWatch(actor.id(), thread.id());
        return new StartedThread(thread.number(), thread.slug());
    }

    /**
     * Replaces the title and first post when {@code version} is the stored one ({@code 409 CONFLICT} otherwise). The
     * author edits while the window is open ({@code 409 EDIT_WINDOW_CLOSED} after), a moderator always; anyone else
     * gets {@code 404 THREAD_NOT_FOUND}, as for an unknown Thread.
     */
    @PreAuthorize("hasAuthority('FORUM_PARTICIPATE')")
    @Transactional
    public ThreadView editThread(ForumActor actor, long number, long version, String title, String bodyHtml) {
        var content = content(title, bodyHtml);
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
        thread.edit(content, now);
        if (!threads.update(thread, version, actor.id().toString())) {
            throw versionConflict();
        }
        thread.stored();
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
        return ThreadViews.full(thread, category, ThreadViews.authorsOf(members, List.of(thread)));
    }

    private ThreadContent content(String title, String bodyHtml) {
        try {
            var clean = sanitizer.sanitize(bodyHtml, SanitizerPolicy.FORUM);
            return ThreadContent.of(title, clean.html(), clean.text());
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
