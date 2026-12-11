package com.edgefromzero.notification.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.notification.email.application.EmailDeliveryExport;
import com.edgefromzero.notification.inapp.application.NotificationExport;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The notification section of a data export (IDN-12): the member's email deliveries, without variables, and their
 * Notifications (NTF-01, Phase 2 plan decision 33).
 */
@Component
public class NotificationDataExporter implements PersonalDataExporter {

    public static final String SECTION = "notification";

    private final EmailDeliveryExport deliveries;
    private final NotificationExport notifications;

    NotificationDataExporter(EmailDeliveryExport deliveries, NotificationExport notifications) {
        this.deliveries = deliveries;
        this.notifications = notifications;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.of(Map.of(
                "emailDeliveries", deliveries.deliveriesOf(userId),
                "notifications", notifications.notificationsOf(userId)));
    }
}
