package com.edgefromzero.notification.emailtemplate.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.notification.emailtemplate.application.EmailTemplateListItem;
import com.edgefromzero.notification.emailtemplate.application.EmailTemplatePreview;
import com.edgefromzero.notification.emailtemplate.application.EmailTemplateView;
import com.edgefromzero.notification.emailtemplate.application.EmailTemplates;
import com.edgefromzero.notification.emailtemplate.application.TemplateEditor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** NTF-08: the Administrators' email template editor. {@code TEMPLATE_EDIT} is checked on the application methods. */
@RestController
@RequestMapping("/api/v1/admin/email-templates")
class EmailTemplateController {

    private final EmailTemplates templates;
    private final ClientIpResolver clientIps;

    EmailTemplateController(EmailTemplates templates, ClientIpResolver clientIps) {
        this.templates = templates;
        this.clientIps = clientIps;
    }

    @GetMapping
    List<EmailTemplateListItem> listEmailTemplates(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return templates.listEmailTemplates();
    }

    @GetMapping("/{code}")
    EmailTemplateView getEmailTemplate(@PathVariable String code, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return templates.getEmailTemplate(code);
    }

    @PutMapping("/{code}")
    EmailTemplateView updateEmailTemplate(
            Authentication authentication,
            @PathVariable String code,
            @Valid @RequestBody SaveEmailTemplateRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return templates.updateEmailTemplate(
                editor(authentication, http),
                code,
                request.subject(),
                request.bodyHtml(),
                request.bodyText(),
                request.version());
    }

    @PostMapping("/{code}/preview")
    EmailTemplatePreview previewEmailTemplate(
            @PathVariable String code,
            @Valid @RequestBody PreviewEmailTemplateRequest request,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return templates.previewEmailTemplate(code, request.subject(), request.bodyHtml(), request.bodyText());
    }

    private TemplateEditor editor(Authentication authentication, HttpServletRequest http) {
        try {
            return new TemplateEditor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
