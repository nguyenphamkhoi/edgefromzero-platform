package com.edgefromzero.notification.inapp.application;

import java.util.List;

/** One page of the Member's Notifications, newest first: {@code page} from 0, {@code size} 1–100. */
public record NotificationPage(List<NotificationView> items, int page, int size, long total) {}
