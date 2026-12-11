package com.edgefromzero.content.preview.application;

import com.edgefromzero.content.post.application.PublicAuthor;
import com.edgefromzero.content.post.application.TopicView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.springframework.lang.Nullable;

/**
 * One Revision of a Post as a Preview link shows it (CMS-15). {@code title}, {@code excerpt} and {@code bodyHtml} are the
 * pinned Revision's (a Revision holds only these three); the Kind, Error text, Topics, Cover, YouTube id and Repo tag are
 * the Post's current values. {@code displayTitle} is the Error text of a Gotcha, the title otherwise (as on the Post
 * page); {@code author} is null when the Post has no Author any more. No email and no internal id but {@code
 * revisionNumber}.
 */
public record PostPreview(
        String title,
        String displayTitle,
        String excerpt,

        @Schema(allowableValues = {"article", "show-notes", "gotcha"})
        String kind,

        @Nullable String errorText,
        String bodyHtml,
        List<TopicView> topics,
        @Nullable String coverUrl,
        @Nullable String coverAlt,
        @Nullable String youtubeId,
        @Nullable String repoRef,
        @Nullable String repoUrl,
        @Nullable PublicAuthor author,
        int revisionNumber,
        Instant revisionCreatedAt,
        Instant expiresAt) {}
