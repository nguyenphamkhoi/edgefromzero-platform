package com.edgefromzero.notification.preference.domain;

import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * The types a Member can set a {@link Channel} for, with the defaults and the allowed channels of Phase 2 plan decision
 * 10. {@link #NEW_POST} is a Preference only (digest or off, never a Notification row). {@link #RULE_ALERT} and
 * {@link #WEEKLY_REVIEW_DUE} are reserved for Phase 3: not listed, not settable, in-app when something writes them.
 * {@link #MODERATION_QUEUE} is listed only for a token with that permission.
 */
public enum PreferenceType {
    REPLY_IN_WATCHED(Channel.DIGEST, EnumSet.allOf(Channel.class), true, null),
    MENTION(Channel.EMAIL, EnumSet.allOf(Channel.class), true, null),
    ANSWER_ACCEPTED(Channel.IN_APP, EnumSet.allOf(Channel.class), true, null),
    REPORT_OUTCOME(Channel.IN_APP, EnumSet.allOf(Channel.class), true, null),
    MODERATION_QUEUE(Channel.IN_APP, EnumSet.allOf(Channel.class), true, "MODERATION_QUEUE"),
    NEW_POST(Channel.DIGEST, EnumSet.of(Channel.DIGEST, Channel.OFF), true, null),
    RULE_ALERT(Channel.IN_APP, EnumSet.of(Channel.IN_APP), false, null),
    WEEKLY_REVIEW_DUE(Channel.IN_APP, EnumSet.of(Channel.IN_APP), false, null);

    private final Channel defaultChannel;
    private final Set<Channel> allowed;
    private final boolean listed;
    private final String permission;

    PreferenceType(Channel defaultChannel, Set<Channel> allowed, boolean listed, String permission) {
        this.defaultChannel = defaultChannel;
        this.allowed = Set.copyOf(allowed);
        this.listed = listed;
        this.permission = permission;
    }

    public Channel defaultChannel() {
        return defaultChannel;
    }

    /** The allowed channels in the order of {@link Channel}. */
    public Set<Channel> allowedChannels() {
        return EnumSet.copyOf(allowed);
    }

    public boolean allows(Channel channel) {
        return allowed.contains(channel);
    }

    /** True when a Member holding {@code permissions} sees and may set this type. */
    public boolean visibleTo(Collection<String> permissions) {
        return listed && (permission == null || permissions.contains(permission));
    }

    /** The Preference behind a Notification of this type (same name). */
    public static PreferenceType of(NotificationType type) {
        return valueOf(type.name());
    }

    /** The type with this exact name, or empty. */
    public static Optional<PreferenceType> parse(String name) {
        for (var type : values()) {
            if (type.name().equals(name)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
