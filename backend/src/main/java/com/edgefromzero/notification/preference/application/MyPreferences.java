package com.edgefromzero.notification.preference.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-04: the signed-in Member reads and sets a channel per notification type. Own rows only ({@code user_id =
 * member}); any signed-in account may call these. {@code permissions} are the token's: {@code MODERATION_QUEUE} is
 * listed and settable only with that permission, otherwise it answers {@code 404} as an unknown type does. No audit
 * entry (a Member's own settings).
 */
@Service
public class MyPreferences {

    private final PreferenceStore store;
    private final Clock clock;

    public MyPreferences(PreferenceStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Every type the Member sees, in the order of {@link PreferenceType}. */
    @Transactional(readOnly = true)
    public List<PreferenceView> listMyNotificationPreferences(UUID member, Collection<String> permissions) {
        var stored = store.channelsOf(member);
        var views = new ArrayList<PreferenceView>();
        for (var type : PreferenceType.values()) {
            if (type.visibleTo(permissions)) {
                views.add(view(type, stored));
            }
        }
        return views;
    }

    /**
     * Sets the channel of one type; setting the current channel again changes nothing visible. An unknown type, a type
     * the Member does not see, is {@code 404}; a channel the type does not offer is {@code 400 CHANNEL_NOT_ALLOWED}.
     */
    @Transactional
    public PreferenceView setMyNotificationPreference(
            UUID member, Collection<String> permissions, String typeName, Channel channel) {
        var type = PreferenceType.parse(typeName)
                .filter(t -> t.visibleTo(permissions))
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Notification type not found."));
        if (channel == null) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "channel is required.");
        }
        if (!type.allows(channel)) {
            throw new BusinessException(
                    NotificationErrorCode.CHANNEL_NOT_ALLOWED,
                    "This notification type offers " + type.allowedChannels() + ".");
        }
        store.upsert(member, type, channel, clock.instant());
        return view(type, Map.of(type, channel));
    }

    private static PreferenceView view(PreferenceType type, Map<PreferenceType, Channel> stored) {
        var channel = stored.get(type);
        return new PreferenceView(
                type,
                channel != null && type.allows(channel) ? channel : type.defaultChannel(),
                type.defaultChannel(),
                List.copyOf(type.allowedChannels()));
    }
}
