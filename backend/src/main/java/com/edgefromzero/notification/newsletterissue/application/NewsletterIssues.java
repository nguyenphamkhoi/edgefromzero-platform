package com.edgefromzero.notification.newsletterissue.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.error.RateLimitedException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.identity.facade.MemberContacts;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.NotificationModuleConfig;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.application.EmailRenderer;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.edgefromzero.notification.newsletterissue.application.NewsletterIssueStore.IssueSendInProgressException;
import com.edgefromzero.notification.newsletterissue.domain.EmailBody;
import com.edgefromzero.notification.newsletterissue.domain.IssueStatus;
import com.edgefromzero.notification.newsletterissue.domain.IssueText;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

/**
 * NTF-07: an Administrator ({@code NEWSLETTER_SEND}, {@code mfa: true}) writes a newsletter issue or builds one from a
 * published Post, edits it while it is a {@code DRAFT}, previews it, sends a test to their own address and starts the
 * send to every confirmed subscriber; {@link NewsletterSender} queues it over the following days within the daily cap.
 * The body is sanitized on every save; the only unescaped output of the {@code NEWSLETTER_ISSUE} template is that body.
 */
@Service
public class NewsletterIssues {

    static final String SENT = "newsletter.sent";
    static final int TEST_SENDS_PER_HOUR = 5;
    static final int MAX_SIZE = 100;
    private static final String TARGET = "newsletter-issue";

    private final NewsletterIssueStore store;
    private final HtmlSanitizer sanitizer;
    private final PostDirectory posts;
    private final MemberContacts contacts;
    private final MemberDirectory members;
    private final EmailDeliveryService deliveries;
    private final EmailRenderer renderer;
    private final AuditRecorder audit;
    private final Clock clock;
    private final String siteUrl;

    NewsletterIssues(
            NewsletterIssueStore store,
            HtmlSanitizer sanitizer,
            PostDirectory posts,
            MemberContacts contacts,
            MemberDirectory members,
            EmailDeliveryService deliveries,
            EmailRenderer renderer,
            AuditRecorder audit,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.store = store;
        this.sanitizer = sanitizer;
        this.posts = posts;
        this.contacts = contacts;
        this.members = members;
        this.deliveries = deliveries;
        this.renderer = renderer;
        this.audit = audit;
        this.clock = clock;
        this.siteUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional
    public NewsletterIssueView createNewsletterIssue(IssueActor actor, String subject, String bodyHtml) {
        return insert(actor, IssueText.subject(subject), body(bodyHtml), null);
    }

    /**
     * A draft from a Published Post: its title as subject, its excerpt and a "Read the post" link to its public page as
     * body. A Post that is not published is unknown to {@link PostDirectory}, so a draft, scheduled, unpublished and
     * unknown Post all answer {@code 409 POST_NOT_PUBLISHED}.
     */
    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional
    public NewsletterIssueView createNewsletterIssueFromPost(IssueActor actor, UUID postId) {
        var post = posts.findPublishedByIds(Set.of(postId)).get(postId);
        if (post == null) {
            throw new BusinessException(
                    NotificationErrorCode.POST_NOT_PUBLISHED, "Only a published post can start an issue.");
        }
        var html = "<p>" + HtmlUtils.htmlEscape(post.excerpt()) + "</p><p><a href=\"" + siteUrl + "/posts/"
                + post.slug() + "\">Read the post</a></p>";
        var subject = post.title().length() > IssueText.MAX_SUBJECT
                ? post.title().substring(0, IssueText.MAX_SUBJECT)
                : post.title();
        return insert(actor, IssueText.subject(subject), body(html), postId);
    }

    /** The issues, newest first, with their progress read in one query per page. */
    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional(readOnly = true)
    public NewsletterIssuePage listNewsletterIssues(@Nullable IssueStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "page starts at 0 and size is 1 to " + MAX_SIZE + ".");
        }
        var issues = store.page(status, page, size);
        var progress = store.progressOf(issues.stream().map(StoredIssue::id).toList());
        var items = issues.stream()
                .map(issue -> NewsletterIssueListItem.of(
                        NewsletterIssueView.of(issue, progress.getOrDefault(issue.id(), IssueProgress.NONE))))
                .toList();
        return new NewsletterIssuePage(items, page, size, store.count(status));
    }

    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional(readOnly = true)
    public NewsletterIssueView getNewsletterIssue(UUID id) {
        return view(find(id));
    }

    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional
    public NewsletterIssueView updateNewsletterIssue(
            IssueActor actor, UUID id, String subject, String bodyHtml, long version) {
        var stored = find(id);
        if (stored.status() != IssueStatus.DRAFT) {
            throw notEditable();
        }
        var cleanSubject = IssueText.subject(subject);
        var cleanBody = body(bodyHtml);
        if (stored.version() != version
                || !store.updateDraft(
                        id, cleanSubject, cleanBody, version, actor.id().toString(), clock.instant())) {
            var now = find(id);
            if (now.status() != IssueStatus.DRAFT) {
                throw notEditable();
            }
            throw new BusinessException(
                    CommonErrorCode.CONFLICT, "The issue changed since you opened it; reload it and edit again.");
        }
        return view(find(id));
    }

    /** The issue as a Subscriber gets it, through the stored {@code NEWSLETTER_ISSUE} template. */
    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional(readOnly = true)
    public NewsletterIssuePreview previewNewsletterIssue(UUID id) {
        var variables = variables(find(id), "");
        variables.put("unsubscribeUrl", siteUrl + "/unsubscribe");
        var rendered = renderer.render(SeedTemplates.NEWSLETTER_ISSUE, variables);
        return new NewsletterIssuePreview(rendered.subject(), rendered.html(), rendered.text());
    }

    /**
     * One delivery of the issue to the Administrator's own verified address, subject {@code [Test] …}, without an
     * unsubscribe scope; at most {@value #TEST_SENDS_PER_HOUR} an hour, counted from the account's deliveries.
     */
    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional
    public void sendNewsletterTest(IssueActor actor, UUID id) {
        var issue = find(id);
        var now = clock.instant();
        if (store.testSendsSince(actor.id(), now.minus(Duration.ofHours(1))) >= TEST_SENDS_PER_HOUR) {
            throw new RateLimitedException(Duration.ofHours(1).toSeconds());
        }
        var address = contacts.emailsOf(Set.of(actor.id())).get(actor.id());
        if (address == null) {
            throw new BusinessException(
                    NotificationErrorCode.EMAIL_NOT_AVAILABLE, "Your account has no verified address to send to.");
        }
        var variables = variables(
                issue, "<p><em>Test send: subscribers get this issue with their own" + " unsubscribe link.</em></p>");
        variables.put("subject", "[Test] " + issue.subject());
        variables.put("unsubscribeUrl", siteUrl + "/unsubscribe");
        deliveries.enqueue(address, actor.id(), SeedTemplates.NEWSLETTER_ISSUE, variables, EmailPriority.NEWSLETTER);
    }

    /**
     * {@code DRAFT} to {@code SENDING} with the number of confirmed subscribers now, in one conditional update, and the
     * audit entry {@code newsletter.sent} in the same transaction. A Subscriber confirmed later does not get this issue.
     */
    @PreAuthorize("hasAuthority('NEWSLETTER_SEND')")
    @Transactional
    public NewsletterIssueView startNewsletterSend(IssueActor actor, UUID id) {
        var issue = find(id);
        if (issue.status() != IssueStatus.DRAFT) {
            throw notSendable();
        }
        if (store.findSending().isPresent()) {
            throw inProgress();
        }
        var recipients = store.countConfirmed();
        if (recipients == 0) {
            throw new BusinessException(NotificationErrorCode.NO_RECIPIENTS, "No subscriber has confirmed yet.");
        }
        var now = clock.instant();
        boolean started;
        try {
            started = store.startSending(id, recipients, actor.id().toString(), now);
        } catch (IssueSendInProgressException | DuplicateKeyException e) {
            throw inProgress();
        }
        if (!started) {
            throw notSendable();
        }
        audit.record(
                NotificationModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        label(actor.id()),
                        SENT,
                        TARGET,
                        id.toString(),
                        actor.ip(),
                        Map.of(),
                        Map.of("recipientCount", recipients),
                        now));
        return view(find(id));
    }

    /** The template variables of a delivery of {@code issue}; {@code extraHtml} is appended to the body. */
    Map<String, Object> variables(StoredIssue issue, String extraHtml) {
        return variablesOf(issue, extraHtml, siteUrl);
    }

    static Map<String, Object> variablesOf(StoredIssue issue, String extraHtml, String siteUrl) {
        var html = issue.bodyHtml() + extraHtml;
        var variables = new HashMap<String, Object>();
        variables.put("subject", issue.subject());
        variables.put("bodyHtml", EmailBody.html(html, siteUrl));
        variables.put("bodyText", EmailBody.text(html, siteUrl));
        return variables;
    }

    private NewsletterIssueView insert(IssueActor actor, String subject, String bodyHtml, @Nullable UUID postId) {
        var id = Ids.newId();
        store.insert(id, subject, bodyHtml, postId, actor.id().toString(), clock.instant());
        return view(find(id));
    }

    private String body(String bodyHtml) {
        var clean = sanitizer.sanitize(bodyHtml, SanitizerPolicy.POST);
        return IssueText.body(clean.html(), clean.text());
    }

    private NewsletterIssueView view(StoredIssue issue) {
        var progress = store.progressOf(List.of(issue.id())).getOrDefault(issue.id(), IssueProgress.NONE);
        return NewsletterIssueView.of(issue, progress);
    }

    private StoredIssue find(UUID id) {
        return store.find(id)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Newsletter issue not found."));
    }

    private String label(UUID actorId) {
        var member = members.find(Set.of(actorId)).get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private static BusinessException notEditable() {
        return new BusinessException(NotificationErrorCode.ISSUE_NOT_EDITABLE, "Only a draft issue can be edited.");
    }

    private static BusinessException notSendable() {
        return new BusinessException(NotificationErrorCode.ISSUE_NOT_SENDABLE, "Only a draft issue can be sent.");
    }

    private static BusinessException inProgress() {
        return new BusinessException(
                NotificationErrorCode.ISSUE_SEND_IN_PROGRESS, "Another issue is still being sent.");
    }
}
