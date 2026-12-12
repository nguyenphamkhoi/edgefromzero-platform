package com.edgefromzero.notification.preference.application;

import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The channel of each recipient of one Notification (NTF-04): the Member's row or the default of Phase 2 plan decision
 * 10, read in one statement in the caller's transaction ({@code notify}'s, or a digest's, NTF-05).
 */
@Component
public class ChannelDecision {

    private final PreferenceStore store;

    public ChannelDecision(PreferenceStore store) {
        this.store = store;
    }

    /** A channel for every id of {@code recipients}. */
    public Map<UUID, Channel> channelsOf(Set<UUID> recipients, NotificationType type) {
        var preference = PreferenceType.of(type);
        var stored = store.channelsOf(recipients, preference);
        var channels = new HashMap<UUID, Channel>();
        for (var recipient : recipients) {
            var channel = stored.get(recipient);
            channels.put(
                    recipient, channel != null && preference.allows(channel) ? channel : preference.defaultChannel());
        }
        return channels;
    }

    /** NTF-05: the Member's channel of every type, their row or the default, in one statement. */
    public Map<PreferenceType, Channel> channelsOfMember(UUID member) {
        var stored = store.channelsOf(member);
        var channels = new EnumMap<PreferenceType, Channel>(PreferenceType.class);
        for (var type : PreferenceType.values()) {
            var channel = stored.get(type);
            channels.put(type, channel != null && type.allows(channel) ? channel : type.defaultChannel());
        }
        return channels;
    }
}
