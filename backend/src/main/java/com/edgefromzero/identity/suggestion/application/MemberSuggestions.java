package com.edgefromzero.identity.suggestion.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-05: the Members a writer can pick after typing {@code @}. Public, so it shows only what a public profile shows,
 * and only {@code ACTIVE} accounts without an active Ban (no pending, banned or deleted ones). The prefix matches the
 * start of a handle without regard to case; the request rate limiter bounds the calls.
 */
@Service
public class MemberSuggestions {

    /** The most Members one answer holds. */
    public static final int LIMIT = 8;

    /** 2–20 of the handle's characters, either case. */
    private static final Pattern PREFIX = Pattern.compile("[A-Za-z0-9_]{2,20}");

    private final MemberSuggestionStore store;
    private final Clock clock;

    public MemberSuggestions(MemberSuggestionStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** {@code 400 VALIDATION_FAILED} for a prefix that is not 2–20 of {@code [A-Za-z0-9_]}. */
    @Transactional(readOnly = true)
    public List<MemberSuggestion> suggest(String prefix) {
        if (prefix == null || !PREFIX.matcher(prefix).matches()) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "prefix must be 2 to 20 letters, digits or underscores.");
        }
        return store.activeByHandlePrefix(prefix.toLowerCase(Locale.ROOT), LIMIT, clock.instant());
    }
}
