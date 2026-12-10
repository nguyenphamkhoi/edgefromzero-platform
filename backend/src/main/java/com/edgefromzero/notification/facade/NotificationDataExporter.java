package com.edgefromzero.notification.facade;

import com.edgefromzero.common.export.ExportPart;
import com.edgefromzero.common.export.PersonalDataExporter;
import com.edgefromzero.notification.email.application.EmailDeliveryExport;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The notification section of a data export (IDN-12): the member's email deliveries, without variables. */
@Component
public class NotificationDataExporter implements PersonalDataExporter {

    public static final String SECTION = "notification";

    private final EmailDeliveryExport deliveries;

    NotificationDataExporter(EmailDeliveryExport deliveries) {
        this.deliveries = deliveries;
    }

    @Override
    public String section() {
        return SECTION;
    }

    @Override
    public ExportPart export(UUID userId) {
        return ExportPart.of(Map.of("emailDeliveries", deliveries.deliveriesOf(userId)));
    }
}
