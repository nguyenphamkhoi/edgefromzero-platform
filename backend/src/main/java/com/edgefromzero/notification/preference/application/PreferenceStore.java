package com.edgefromzero.notification.preference.application;

import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * SQL of {@code notification.preferences} (NTF-04); every method runs in the caller's transaction. Only the rows a
 * Member set are stored: a type without a row has its default (Phase 2 plan decision 10).
 */
public interface PreferenceStore {

    /** The Member's stored rows (a type the code no longer knows is left out). */
    Map<PreferenceType, Channel> channelsOf(UUID userId);

    /** The stored channel of {@code type} for those of {@code userIds} that have a row, in one statement. */
    Map<UUID, Channel> channelsOf(Set<UUID> userIds, PreferenceType type);

    /** Inserts the row or changes its channel. */
    void upsert(UUID userId, PreferenceType type, Channel channel, Instant now);

    /** Deletes every row of the Member (the account was deleted); returns how many. */
    int deleteOfUser(UUID userId);

    /** Every row of the Member for the data export, in the order of the types. */
    List<ExportedPreference> allOf(UUID userId);

    /** One row of the data export. */
    record ExportedPreference(String type, Channel channel, Instant updatedAt) {}
}
