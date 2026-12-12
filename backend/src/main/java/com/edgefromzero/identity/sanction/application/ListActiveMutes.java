package com.edgefromzero.identity.sanction.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.time.Clock;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ADM-04: the active Mutes for the moderation workspace, to staff with {@code SANCTION_VIEW} only. */
@Service
public class ListActiveMutes {

    public static final int MAX_SIZE = 100;
    public static final int MAX_QUERY_LENGTH = 100;

    private final ActiveMuteStore store;
    private final Clock clock;

    public ListActiveMutes(ActiveMuteStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('SANCTION_VIEW')")
    @Transactional(readOnly = true)
    public ActiveMutePage list(@Nullable String q, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
        var text = q == null || q.isBlank() ? null : q.trim();
        if (text != null && text.length() > MAX_QUERY_LENGTH) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "q has at most 100 characters.");
        }
        var now = clock.instant();
        var items = store.activeMutes(text, now, (long) page * size, size);
        return new ActiveMutePage(items, page, size, store.countActiveMutes(text, now));
    }
}
