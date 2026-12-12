package com.edgefromzero.forum.report.application;

import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * ADM-04: one hidden Thread or Reply. {@code number} is the Thread's number (for a Reply its Thread's) and
 * {@code replyNumber} the Reply's number (null for a Thread), the path of FRM-08's restore endpoints; {@code snippet} the
 * Thread's title or the first 200 characters of the Reply's text; {@code authorHandle} null for a system Thread or a
 * deleted account; {@code openReports} the open Reports on it; {@code hiddenSince} its last change, the hide.
 */
public record HiddenContentItem(
        ReportTargetType targetType,
        UUID targetId,
        long number,
        @Nullable Integer replyNumber,
        String snippet,
        @Nullable String authorHandle,
        long openReports,
        Instant hiddenSince) {}
