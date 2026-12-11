package com.edgefromzero.content.sitepage.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CMS-18: every visitor reads a Site page by its fixed slug; any other slug is {@code 404}
 * (no row: {@code site_pages_slug_chk} holds the set). */
@Service
public class ReadSitePages {

    private final SitePageStore pages;

    public ReadSitePages(SitePageStore pages) {
        this.pages = pages;
    }

    @Transactional(readOnly = true)
    public PublicSitePageView readSitePage(String slug) {
        return pages.findBySlug(slug)
                .map(PublicSitePageView::of)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Page not found."));
    }
}
