package com.edgefromzero.content.post.application;

import java.util.List;

/** The fields an Author sends to create or edit a Post; checked by the domain, the body sanitized. */
public record PostCommand(
        String title,
        String excerpt,
        String kind,
        String errorText,
        String bodyHtml,
        List<String> topics,
        String coverKey,
        String coverAlt,
        String youtubeId,
        String repoRef) {}
