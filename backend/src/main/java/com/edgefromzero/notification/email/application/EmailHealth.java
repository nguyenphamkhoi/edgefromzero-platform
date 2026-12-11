package com.edgefromzero.notification.email.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.notification.NotificationModuleConfig;
import com.edgefromzero.notification.email.domain.DeliveryStatus;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.notification.email.domain.MaskedAddress;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADM-06: an Administrator ({@code EMAIL_HEALTH}, {@code mfa: true}) lists the failed email deliveries, retries one
 * ({@code FAILED} to {@code PENDING}: the sender job and the daily cap apply as usual) or discards it ({@code FAILED} to
 * {@code DISCARDED}). Addresses are masked, errors cut to 500 characters, variables never returned; each action records
 * {@code email-delivery.retried} or {@code email-delivery.discarded} in the notification module.
 */
@Service
public class EmailHealth {

    public static final int MAX_SIZE = 100;
    public static final int ERROR_PREVIEW = 500;
    static final String RETRIED = "email-delivery.retried";
    static final String DISCARDED = "email-delivery.discarded";
    private static final String TARGET = "email-delivery";
    private static final List<DeliveryStatus> LISTED =
            List.of(DeliveryStatus.FAILED, DeliveryStatus.PENDING, DeliveryStatus.DISCARDED);

    /** The Administrator acting and the request's address (null when there is none). */
    public record StaffActor(UUID id, @Nullable String ip) {}

    /** A delivery in the Administrators' list: the address masked, no variables. */
    public record DeliveryView(
            UUID id,
            String toAddress,
            @Nullable UUID userId,
            String templateCode,
            EmailPriority priority,
            DeliveryStatus status,
            int attempts,
            @Nullable String lastError,
            Instant nextAttemptAt,
            Instant createdAt) {}

    public record DeliveryPage(List<DeliveryView> items, int page, int size, long total) {}

    private final EmailDeliveries deliveries;
    private final MemberDirectory members;
    private final AuditRecorder audit;
    private final Clock clock;

    EmailHealth(EmailDeliveries deliveries, MemberDirectory members, AuditRecorder audit, Clock clock) {
        this.deliveries = deliveries;
        this.members = members;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code status} null means {@code FAILED}; {@code template} null means every template. */
    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional(readOnly = true)
    public DeliveryPage listFailedDeliveries(@Nullable String status, @Nullable String template, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 100.");
        }
        var wanted = status(status);
        var items = deliveries.find(wanted, template, page, size).stream()
                .map(EmailHealth::view)
                .toList();
        return new DeliveryPage(items, page, size, deliveries.count(wanted, template));
    }

    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional
    public DeliveryView retryDelivery(StaffActor actor, UUID id) {
        return change(actor, id, deliveries.retryFailed(id), RETRIED, DeliveryStatus.PENDING);
    }

    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional
    public DeliveryView discardDelivery(StaffActor actor, UUID id) {
        return change(actor, id, deliveries.discardFailed(id), DISCARDED, DeliveryStatus.DISCARDED);
    }

    private DeliveryView change(StaffActor actor, UUID id, boolean changed, String action, DeliveryStatus to) {
        var row = deliveries
                .findListed(id)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Email delivery not found."));
        if (!changed) {
            throw new BusinessException(
                    NotificationErrorCode.DELIVERY_STATE_INVALID, "Only a failed email delivery can be changed.");
        }
        audit.record(
                NotificationModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(),
                        label(actor.id()),
                        action,
                        TARGET,
                        id.toString(),
                        actor.ip(),
                        Map.of("status", DeliveryStatus.FAILED.name()),
                        Map.of("status", to.name(), "templateCode", row.templateCode()),
                        clock.instant()));
        return view(row);
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(UUID actorId) {
        var member = members.find(Set.of(actorId)).get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private static DeliveryView view(EmailDeliveries.Listed row) {
        var error = row.lastError();
        return new DeliveryView(
                row.id(),
                MaskedAddress.of(row.to()),
                row.userId(),
                row.templateCode(),
                row.priority(),
                row.status(),
                row.attempts(),
                error == null || error.length() <= ERROR_PREVIEW ? error : error.substring(0, ERROR_PREVIEW),
                row.nextAttemptAt(),
                row.createdAt());
    }

    private static DeliveryStatus status(@Nullable String status) {
        if (status == null) {
            return DeliveryStatus.FAILED;
        }
        return LISTED.stream()
                .filter(s -> s.name().equals(status))
                .findFirst()
                .orElseThrow(() -> invalid("status must be FAILED, PENDING or DISCARDED."));
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }
}
