package com.edgefromzero.notification.preference;

import com.edgefromzero.notification.preference.application.PreferenceStore;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** An in-memory {@link PreferenceStore} for unit tests. */
public class FakePreferenceStore implements PreferenceStore {

    private final Map<UUID, Map<PreferenceType, Channel>> rows = new HashMap<>();
    private final Map<UUID, Map<PreferenceType, Instant>> updated = new HashMap<>();
    public int batchedReads;

    @Override
    public Map<PreferenceType, Channel> channelsOf(UUID userId) {
        return new EnumMap<>(rows.getOrDefault(userId, new EnumMap<>(PreferenceType.class)));
    }

    @Override
    public Map<UUID, Channel> channelsOf(Set<UUID> userIds, PreferenceType type) {
        batchedReads++;
        var found = new HashMap<UUID, Channel>();
        for (var id : userIds) {
            var channel = rows.getOrDefault(id, Map.of()).get(type);
            if (channel != null) {
                found.put(id, channel);
            }
        }
        return found;
    }

    @Override
    public void upsert(UUID userId, PreferenceType type, Channel channel, Instant now) {
        rows.computeIfAbsent(userId, id -> new EnumMap<>(PreferenceType.class)).put(type, channel);
        updated.computeIfAbsent(userId, id -> new EnumMap<>(PreferenceType.class))
                .put(type, now);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var gone = rows.remove(userId);
        updated.remove(userId);
        return gone == null ? 0 : gone.size();
    }

    @Override
    public List<ExportedPreference> allOf(UUID userId) {
        var all = new ArrayList<ExportedPreference>();
        rows.getOrDefault(userId, Map.of())
                .forEach((type, channel) -> all.add(new ExportedPreference(
                        type.name(), channel, updated.get(userId).get(type))));
        return all;
    }
}
