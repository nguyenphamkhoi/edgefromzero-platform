package com.edgefromzero.notification.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.notification.digest.application.DigestExport;
import com.edgefromzero.notification.email.application.EmailDeliveryExport;
import com.edgefromzero.notification.inapp.application.NotificationExport;
import com.edgefromzero.notification.newsletter.application.NewsletterExport;
import com.edgefromzero.notification.preference.application.PreferenceExport;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The notification section of a data export (IDN-12): the member's email deliveries, without variables, and their
 * Notifications (NTF-01), the channels they set (NTF-04), their digest frequency (NTF-05) and their newsletter
 * subscription (NTF-06; Phase 2 plan decision 33).
 */
@Component
public class NotificationDataExporter implements PersonalDataExporter {

    public static final String SECTION = "notification";

    private final EmailDeliveryExport deliveries;
    private final NotificationExport notifications;
    private final PreferenceExport preferences;
    private final NewsletterExport newsletter;
    private final DigestExport digest;

    NotificationDataExporter(
            EmailDeliveryExport deliveries,
            NotificationExport notifications,
            PreferenceExport preferences,
            NewsletterExport newsletter,
            DigestExport digest) {
        this.deliveries = deliveries;
        this.notifications = notifications;
        this.preferences = preferences;
        this.newsletter = newsletter;
        this.digest = digest;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.of(Map.of(
                "emailDeliveries", deliveries.deliveriesOf(userId),
                "notifications", notifications.notificationsOf(userId),
                "preferences", preferences.preferencesOf(userId),
                "newsletter", newsletter.subscriptionsOf(userId),
                "digestFrequency", digest.frequencyOf(userId)));
    }
}
