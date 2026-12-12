package com.edgefromzero.notification.preference.application;

import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.util.List;

/** One notification type on the Member's preferences page: the current channel, the default and the choices. */
public record PreferenceView(
        PreferenceType type, Channel channel, Channel defaultChannel, List<Channel> allowedChannels) {}
