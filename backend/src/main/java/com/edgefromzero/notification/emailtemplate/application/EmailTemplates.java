package com.edgefromzero.notification.emailtemplate.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.NotificationModuleConfig;
import com.edgefromzero.notification.email.application.UnsavedTemplateRenderer;
import com.edgefromzero.notification.email.domain.EmailTemplate;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.edgefromzero.notification.email.domain.TemplateCheck;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-08: an Administrator ({@code TEMPLATE_EDIT}, {@code mfa: true}) lists the email templates, opens one, previews
 * unsaved text with sample values and saves it. Every save and preview runs {@link TemplateCheck} on the subject and
 * both bodies ({@code 400 TEMPLATE_INVALID}); a save uses optimistic locking ({@code 409 TEMPLATE_VERSION_CONFLICT}) and
 * records {@code email-template.updated} without any body text. The renderer reads the table on every render, so a
 * saved text is used by the next email at once.
 */
@Service
public class EmailTemplates {

    static final String UPDATED = "email-template.updated";
    private static final String TARGET = "email-template";

    private final EmailTemplateStore store;
    private final UnsavedTemplateRenderer renderer;
    private final AuditRecorder audit;
    private final MemberDirectory members;
    private final Clock clock;
    private final String siteUrl;

    EmailTemplates(
            EmailTemplateStore store,
            UnsavedTemplateRenderer renderer,
            AuditRecorder audit,
            MemberDirectory members,
            Clock clock,
            @Value("${platform.public-url}") String publicUrl) {
        this.store = store;
        this.renderer = renderer;
        this.audit = audit;
        this.members = members;
        this.clock = clock;
        this.siteUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Every stored template, in the order of {@link SeedTemplates#CODES}. */
    @PreAuthorize("hasAuthority('TEMPLATE_EDIT')")
    @Transactional(readOnly = true)
    public List<EmailTemplateListItem> listEmailTemplates() {
        return store.findAll().stream()
                .sorted(Comparator.comparingInt((StoredTemplate t) -> position(t.code()))
                        .thenComparing(StoredTemplate::code))
                .map(t -> new EmailTemplateListItem(t.code(), t.subject(), t.variables(), edited(t), t.updatedAt()))
                .toList();
    }

    @PreAuthorize("hasAuthority('TEMPLATE_EDIT')")
    @Transactional(readOnly = true)
    public EmailTemplateView getEmailTemplate(String code) {
        return EmailTemplateView.of(find(code));
    }

    /**
     * Replaces the subject and both bodies when {@code version} is the stored one. A text that fails the check leaves the
     * stored one untouched.
     */
    @PreAuthorize("hasAuthority('TEMPLATE_EDIT')")
    @Transactional
    public EmailTemplateView updateEmailTemplate(
            TemplateEditor editor, String code, String subject, String bodyHtml, String bodyText, long version) {
        var stored = find(code);
        var changed = new EmailTemplate(code, subject, bodyHtml, bodyText, stored.variables());
        TemplateCheck.check(changed);
        if (stored.version() != version) {
            throw versionConflict();
        }
        var now = clock.instant();
        if (!store.update(
                code, subject, bodyHtml, bodyText, version, editor.id().toString(), now)) {
            throw versionConflict();
        }
        var fields = new ArrayList<String>();
        if (!stored.subject().equals(subject)) {
            fields.add("subject");
        }
        if (!stored.bodyHtml().equals(bodyHtml)) {
            fields.add("bodyHtml");
        }
        if (!stored.bodyText().equals(bodyText)) {
            fields.add("bodyText");
        }
        var after = new LinkedHashMap<String, Object>();
        after.put("subject", subject);
        after.put("changed", List.copyOf(fields));
        audit.record(
                NotificationModuleConfig.SCHEMA,
                new AuditEntry(
                        editor.id(),
                        label(editor.id()),
                        UPDATED,
                        TARGET,
                        code,
                        editor.ip(),
                        Map.of("subject", stored.subject()),
                        after,
                        now));
        return new EmailTemplateView(code, subject, bodyHtml, bodyText, stored.variables(), version + 1);
    }

    /** Renders the unsaved text with a sample value per variable, through the real renderer; sends nothing. */
    @PreAuthorize("hasAuthority('TEMPLATE_EDIT')")
    @Transactional(readOnly = true)
    public EmailTemplatePreview previewEmailTemplate(String code, String subject, String bodyHtml, String bodyText) {
        var stored = find(code);
        var template = new EmailTemplate(code, subject, bodyHtml, bodyText, stored.variables());
        var rendered = renderer.renderUnsaved(template, SampleValues.of(stored.variables(), siteUrl));
        return new EmailTemplatePreview(rendered.subject(), rendered.html(), rendered.text());
    }

    private StoredTemplate find(String code) {
        return store.find(code)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Email template not found."));
    }

    /** True when the subject or a body differs from the seed files; a code without seed files counts as edited. */
    private static boolean edited(StoredTemplate stored) {
        if (!SeedTemplates.CODES.contains(stored.code())) {
            return true;
        }
        var seed = SeedTemplates.load(stored.code());
        return !seed.subject().equals(stored.subject())
                || !seed.bodyHtml().equals(stored.bodyHtml())
                || !seed.bodyText().equals(stored.bodyText());
    }

    private static int position(String code) {
        var index = SeedTemplates.CODES.indexOf(code);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(UUID actorId) {
        var member = members.find(Set.of(actorId)).get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                NotificationErrorCode.TEMPLATE_VERSION_CONFLICT,
                "The template changed since you opened it; reload it and edit again.");
    }
}
