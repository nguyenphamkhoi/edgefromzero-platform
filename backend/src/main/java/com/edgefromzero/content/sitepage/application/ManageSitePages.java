package com.edgefromzero.content.sitepage.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.html.HtmlSanitizer;
import com.edgefromzero.common.html.SanitizerPolicy;
import com.edgefromzero.content.ContentModuleConfig;
import com.edgefromzero.content.sitepage.domain.SitePage;
import com.edgefromzero.content.sitepage.domain.SitePageRejectedException;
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
 * CMS-18: an Administrator ({@code SITE_SETTINGS}, which needs {@code mfa: true}) reads and rewrites the three Site
 * pages. The body goes through the sanitizer's POST policy on every save; a save is live at once and records the audit
 * entry {@code page.updated} (title and body length, never the text).
 */
@Service
public class ManageSitePages {

    static final String UPDATED = "page.updated";
    static final String TARGET = "page";

    private final SitePageStore pages;
    private final HtmlSanitizer sanitizer;
    private final AuditRecorder audit;
    private final MemberDirectory members;
    private final Clock clock;

    public ManageSitePages(
            SitePageStore pages, HtmlSanitizer sanitizer, AuditRecorder audit, MemberDirectory members, Clock clock) {
        this.pages = pages;
        this.sanitizer = sanitizer;
        this.audit = audit;
        this.members = members;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('SITE_SETTINGS')")
    @Transactional(readOnly = true)
    public List<SitePageListItem> listSitePages() {
        return pages.findAll().stream().map(SitePageListItem::of).toList();
    }

    @PreAuthorize("hasAuthority('SITE_SETTINGS')")
    @Transactional(readOnly = true)
    public SitePageView findSitePageForEdit(String slug) {
        return SitePageView.of(find(slug));
    }

    /**
     * Replaces the title and body when {@code version} is the stored one. Two saves with one version: one wins, the other
     * is {@code 409 PAGE_VERSION_CONFLICT}.
     */
    @PreAuthorize("hasAuthority('SITE_SETTINGS')")
    @Transactional
    public SitePageView saveSitePage(PageEditor editor, String slug, String title, String bodyHtml, long version) {
        var page = find(slug);
        if (page.version() != version) {
            throw versionConflict();
        }
        var now = clock.instant();
        var clean = sanitizer.sanitize(bodyHtml, SanitizerPolicy.POST);
        SitePage changed;
        try {
            changed = page.rewrite(title, clean.html(), now);
        } catch (SitePageRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
        var actor = editor.id().toString();
        if (!pages.update(changed, actor)) {
            throw versionConflict();
        }
        audit.record(
                ContentModuleConfig.SCHEMA,
                new AuditEntry(
                        editor.id(),
                        label(editor.id()),
                        UPDATED,
                        TARGET,
                        slug,
                        editor.ip(),
                        null,
                        Map.of(
                                "title",
                                changed.title(),
                                "bodyLength",
                                changed.bodyHtml().length()),
                        now));
        return SitePageView.of(new SitePage(
                changed.id(), changed.slug(), changed.title(), changed.bodyHtml(), changed.version() + 1, now));
    }

    private SitePage find(String slug) {
        return pages.findBySlug(slug)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Page not found."));
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(UUID actorId) {
        var member = members.find(Set.of(actorId)).get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                SitePageErrorCode.PAGE_VERSION_CONFLICT,
                "The page changed since you opened it; reload it and edit again.");
    }
}
