package com.edgefromzero.notification.newsletterissue.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.notification.newsletterissue.application.IssueActor;
import com.edgefromzero.notification.newsletterissue.application.NewsletterIssuePage;
import com.edgefromzero.notification.newsletterissue.application.NewsletterIssuePreview;
import com.edgefromzero.notification.newsletterissue.application.NewsletterIssueView;
import com.edgefromzero.notification.newsletterissue.application.NewsletterIssues;
import com.edgefromzero.notification.newsletterissue.domain.IssueStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** NTF-07: the Administrators' newsletter issues. {@code NEWSLETTER_SEND} is checked on the application methods. */
@RestController
@RequestMapping("/api/v1/admin/newsletter/issues")
class NewsletterIssueController {

    private final NewsletterIssues issues;
    private final ClientIpResolver clientIps;

    NewsletterIssueController(NewsletterIssues issues, ClientIpResolver clientIps) {
        this.issues = issues;
        this.clientIps = clientIps;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    NewsletterIssueView createNewsletterIssue(
            Authentication authentication,
            @Valid @RequestBody CreateNewsletterIssueRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return issues.createNewsletterIssue(actor(authentication, http), request.subject(), request.bodyHtml());
    }

    @PostMapping("/from-post/{postId}")
    @ResponseStatus(HttpStatus.CREATED)
    NewsletterIssueView createNewsletterIssueFromPost(
            Authentication authentication,
            @PathVariable UUID postId,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return issues.createNewsletterIssueFromPost(actor(authentication, http), postId);
    }

    @GetMapping
    NewsletterIssuePage listNewsletterIssues(
            @RequestParam(required = false) @Nullable IssueStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return issues.listNewsletterIssues(status, page, size);
    }

    @GetMapping("/{id}")
    NewsletterIssueView getNewsletterIssue(@PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return issues.getNewsletterIssue(id);
    }

    @PutMapping("/{id}")
    NewsletterIssueView updateNewsletterIssue(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateNewsletterIssueRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return issues.updateNewsletterIssue(
                actor(authentication, http), id, request.subject(), request.bodyHtml(), request.version());
    }

    @GetMapping("/{id}/preview")
    NewsletterIssuePreview previewNewsletterIssue(@PathVariable UUID id, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return issues.previewNewsletterIssue(id);
    }

    @PostMapping("/{id}/test")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void sendNewsletterTest(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        issues.sendNewsletterTest(actor(authentication, http), id);
    }

    @PostMapping("/{id}/send")
    @ResponseStatus(HttpStatus.ACCEPTED)
    NewsletterIssueView startNewsletterSend(
            Authentication authentication,
            @PathVariable UUID id,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return issues.startNewsletterSend(actor(authentication, http), id);
    }

    private IssueActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new IssueActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
