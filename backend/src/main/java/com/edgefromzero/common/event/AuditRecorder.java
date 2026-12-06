package com.edgefromzero.common.event;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records a sensitive action (ARCHITECTURE 7.3) by publishing {@code <module>.audit.recorded} version 1 through the
 * outbox, in the caller's transaction; the admin module's subscriber stores it in the audit log.
 */
@Component
public class AuditRecorder {

    public static final int VERSION = 1;

    private final OutboxPublisher publisher;

    public AuditRecorder(OutboxPublisher publisher) {
        this.publisher = publisher;
    }

    /** {@code module} is the recording module's schema; returns the event id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID record(String module, AuditEntry entry) {
        return publisher.publish(module, EventSchemas.require(module) + ".audit.recorded", VERSION, entry);
    }
}
