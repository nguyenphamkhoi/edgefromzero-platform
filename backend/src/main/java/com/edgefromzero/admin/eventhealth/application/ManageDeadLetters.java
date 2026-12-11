package com.edgefromzero.admin.eventhealth.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.DeadLetters;
import com.edgefromzero.common.event.EventSchemas;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ADM-06: an Administrator ({@code EMAIL_HEALTH}, {@code mfa: true}) lists, re-drives and discards the Dead letters of
 * the six modules. A re-drive or a discard writes only in the Dead letter's own schema, its audit entry included
 * ({@link DeadLetters}, Phase 2 decision 49); this module writes nothing.
 */
@Service
public class ManageDeadLetters {

    public static final int MAX_SIZE = 100;

    /** The Administrator acting and the request's address (null when there is none). */
    public record StaffActor(UUID id, @Nullable String ip) {}

    public record DeadLetterPage(List<DeadLetters.Item> items, int page, int size, long total) {}

    private final DeadLetters deadLetters;
    private final MemberDirectory members;

    public ManageDeadLetters(DeadLetters deadLetters, MemberDirectory members) {
        this.deadLetters = deadLetters;
        this.members = members;
    }

    /** {@code module} null means all six; {@code status} null means {@code DEAD}. */
    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional(readOnly = true)
    public DeadLetterPage listDeadLetters(@Nullable String module, @Nullable String status, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to 100.");
        }
        if (module != null && !EventSchemas.ALL.contains(module)) {
            throw invalid("module must be one of " + String.join(", ", EventSchemas.ALL) + ".");
        }
        var result = deadLetters.list(module, status(status), page, size);
        return new DeadLetterPage(result.items(), page, size, result.total());
    }

    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional(readOnly = true)
    public DeadLetters.Detail viewDeadLetter(String module, UUID id) {
        return deadLetters.find(known(module), id).orElseThrow(ManageDeadLetters::notFound);
    }

    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional
    public DeadLetters.Item redriveDeadLetter(StaffActor actor, String module, UUID id) {
        return done(deadLetters.redrive(known(module), id, actorOf(actor)));
    }

    @PreAuthorize("hasAuthority('EMAIL_HEALTH')")
    @Transactional
    public void discardDeadLetter(StaffActor actor, String module, UUID id) {
        done(deadLetters.discard(known(module), id, actorOf(actor)));
    }

    private static DeadLetters.Item done(DeadLetters.Outcome outcome) {
        return switch (outcome) {
            case DeadLetters.Done done -> done.item();
            case DeadLetters.NotFound ignored -> throw notFound();
            case DeadLetters.StateInvalid ignored ->
                throw new BusinessException(
                        DeadLetterErrorCode.DEAD_LETTER_STATE_INVALID,
                        "This dead letter cannot be changed in its current status.");
            case DeadLetters.NotRedrivable ignored ->
                throw new BusinessException(
                        DeadLetterErrorCode.DEAD_LETTER_NOT_REDRIVABLE,
                        "This dead letter belongs to a sensitive event and cannot be re-driven.");
        };
    }

    /** The handle through the identity facade; the account id when the account is gone. */
    private DeadLetters.Actor actorOf(StaffActor actor) {
        var member = members.find(Set.of(actor.id())).get(actor.id());
        return new DeadLetters.Actor(actor.id(), member == null ? actor.id().toString() : member.handle(), actor.ip());
    }

    /** A path module outside the six is a missing resource, never SQL text. */
    private static String known(String module) {
        if (!EventSchemas.ALL.contains(module)) {
            throw notFound();
        }
        return module;
    }

    private static DeadLetters.Status status(@Nullable String status) {
        if (status == null) {
            return DeadLetters.Status.DEAD;
        }
        try {
            return DeadLetters.Status.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw invalid("status must be DEAD, REDRIVE or REDRIVEN.");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "Dead letter not found.");
    }
}
