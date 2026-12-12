package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.time.Instant;
import java.util.UUID;

/** One Notification in the Member's bell and list: {@code title} is plain text, {@code link} a site-relative path. */
public record NotificationView(
        UUID id, NotificationType type, String title, String link, boolean read, Instant createdAt) {}
