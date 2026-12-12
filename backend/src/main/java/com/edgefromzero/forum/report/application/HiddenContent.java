package com.edgefromzero.forum.report.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.ArrayList;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADM-04: the hidden Threads and Replies for holders of {@code MODERATION_QUEUE}, newest hidden first, with their open
 * Reports; a post that waits for approval (FRM-14) or a soft-deleted one is not listed. The authors come from one batched
 * {@link MemberDirectory} call per page. Restoring is FRM-08's endpoints.
 */
@Service
public class HiddenContent {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;
    public static final int MAX_QUERY = 100;

    private final HiddenContentStore store;
    private final MemberDirectory members;

    public HiddenContent(HiddenContentStore store, MemberDirectory members) {
        this.store = store;
        this.members = members;
    }

    /**
     * One page; {@code targetType} {@code THREAD}, {@code REPLY} or null for both; {@code q} (trimmed, blank for none, at
     * most 100 characters) searches the Thread's title and first post or the Reply's text. A {@code MEMBER} type, a
     * longer {@code q}, {@code page} &lt; 0 or {@code size} outside 1–100 is a {@code 400 VALIDATION_FAILED}.
     */
    @PreAuthorize("hasAuthority('MODERATION_QUEUE')")
    @Transactional(readOnly = true)
    public HiddenContentPage listHiddenContent(
            @Nullable ReportTargetType targetType, @Nullable String q, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        if (targetType == ReportTargetType.MEMBER) {
            throw invalid("targetType must be THREAD or REPLY.");
        }
        var query = q == null || q.isBlank() ? null : q.trim();
        if (query != null && query.length() > MAX_QUERY) {
            throw invalid("q must be at most " + MAX_QUERY + " characters.");
        }
        var entries = store.hidden(targetType, query, page, size);
        var authors = new ArrayList<UUID>();
        entries.forEach(entry -> authors.add(entry.authorId()));
        var found = Members.find(members, authors);
        var items = entries.stream()
                .map(entry -> {
                    var author = entry.authorId() == null ? null : found.get(entry.authorId());
                    return new HiddenContentItem(
                            entry.targetType(),
                            entry.targetId(),
                            entry.threadNumber(),
                            entry.replyNumber(),
                            entry.snippet(),
                            author == null ? null : author.handle(),
                            entry.openReports(),
                            entry.hiddenSince());
                })
                .toList();
        return new HiddenContentPage(items, page, size, store.countHidden(targetType, query));
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
