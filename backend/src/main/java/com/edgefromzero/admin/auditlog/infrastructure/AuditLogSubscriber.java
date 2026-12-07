package com.edgefromzero.admin.auditlog.infrastructure;

import com.edgefromzero.admin.auditlog.application.RecordAudit;
import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import org.springframework.stereotype.Component;

/** Subscriber {@code admin.audit-log} on {@code *.audit.recorded}: one insert per event. */
@Component
public class AuditLogSubscriber {

    private final RecordAudit recordAudit;

    AuditLogSubscriber(RecordAudit recordAudit) {
        this.recordAudit = recordAudit;
    }

    @EventSubscriber(name = "admin.audit-log", patterns = "*.audit.recorded", schema = "admin")
    public void on(EventEnvelope event) {
        recordAudit.record(event);
    }
}
