package com.edgefromzero.notification.preference.api;

import com.edgefromzero.notification.preference.domain.Channel;
import jakarta.validation.constraints.NotNull;

/** The new channel of one notification type. */
public record SetPreferenceRequest(@NotNull Channel channel) {}
