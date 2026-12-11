package com.edgefromzero.identity.suggestion.application;

import java.time.Instant;
import java.util.List;

/** The read behind the {@code @} autocomplete (FRM-05). */
public interface MemberSuggestionStore {

    /**
     * At most {@code limit} {@code ACTIVE} accounts without a Ban active at {@code now} whose handle starts with
     * {@code prefix} (lower case, {@code [a-z0-9_]} only), by handle.
     */
    List<MemberSuggestion> activeByHandlePrefix(String prefix, int limit, Instant now);
}
