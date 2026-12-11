package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.notification.inapp.application.NotificationStore.ExportedNotification;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Notifications part of a member's data export (Phase 2 plan decision 33): type, title, link and the two times. */
@Component
public class NotificationExport {

    private final NotificationStore store;

    NotificationExport(NotificationStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedNotification> notificationsOf(UUID userId) {
        return store.allOf(userId);
    }
}
