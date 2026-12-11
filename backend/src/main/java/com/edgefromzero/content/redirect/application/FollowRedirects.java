package com.edgefromzero.content.redirect.application;

import com.edgefromzero.content.redirect.domain.RedirectPath;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-06: the public API's {@code 301} for an old Slug. Only a Redirect whose target is a Published Post answers, so a
 * Draft's Slug never leaks; the hit is counted here, and only here (Phase 2 decision 48).
 */
@Service
public class FollowRedirects {

    private final RedirectStore redirects;
    private final Clock clock;

    public FollowRedirects(RedirectStore redirects, Clock clock) {
        this.redirects = redirects;
        this.clock = clock;
    }

    /** The Slug that {@code /posts/<slug>/} redirects to, counting the hit; empty when there is none to follow. */
    @Transactional
    public Optional<String> followPostRedirect(String slug) {
        return RedirectPath.tryParse("/posts/" + slug + "/")
                .flatMap(from -> redirects.hitPublished(from, clock.instant()))
                .map(RedirectPath::slug);
    }
}
