package com.edgefromzero.content.view.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.content.view.domain.KnownBots;
import com.edgefromzero.content.view.domain.VisitorHash;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMS-13: the ping of the Post page counts one View per visitor, Post and UTC day. Only a Published Post is counted; any
 * other Slug is {@code 404}. A known bot, a repeat and a first visit answer alike. The IP and the user agent go into the
 * Visitor hash only and are never stored or logged.
 */
@Service
public class RecordPostView {

    private final ViewStore views;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public RecordPostView(ViewStore views, Clock clock) {
        this.views = views;
        this.clock = clock;
    }

    @Transactional
    public void recordPostView(String slug, String clientIp, String userAgent) {
        var postId = views.findPublishedPostId(slug)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Post not found."));
        if (KnownBots.isBot(userAgent)) {
            return;
        }
        var day = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        var candidate = new byte[VisitorHash.SALT_BYTES];
        random.nextBytes(candidate);
        views.saltOf(day, candidate)
                .ifPresent(salt -> views.recordView(postId, day, VisitorHash.of(salt, day, clientIp, userAgent)));
    }
}
