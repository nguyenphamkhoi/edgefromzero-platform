package com.edgefromzero.journal.setup.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.setup.domain.Setup;
import com.edgefromzero.journal.setup.domain.SetupDetails;
import com.edgefromzero.journal.setup.domain.SetupRejectedException;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-04: a Member keeps their playbook of Setups ({@code JOURNAL_USE}). Every method reads or writes only the caller's
 * rows: another Member's Setup answers {@code 404 SETUP_NOT_FOUND}, as an unknown one does, whatever the caller's
 * roles. Not audited (Phase 3 plan, decision 30); no event.
 */
@Service
public class MySetups {

    public static final int MAX_SIZE = 100;

    private final SetupStore setups;
    private final Clock clock;

    public MySetups(SetupStore setups, Clock clock) {
        this.setups = setups;
        this.clock = clock;
    }

    /** The caller's Setups of {@code active} ({@code true}, {@code false} or {@code all}) by name. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public SetupPage listMySetups(UUID member, String active, int page, int size) {
        var filter = ActiveFilter.of(active);
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        var items = setups.pageOf(member, filter, page, size).stream()
                .map(SetupView::of)
                .toList();
        return new SetupPage(items, page, size, setups.count(member, filter));
    }

    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public SetupView getMySetup(UUID member, UUID id) {
        return SetupView.of(owned(member, id));
    }

    /** A new, active Setup; a name the caller already uses is {@code 409 SETUP_NAME_TAKEN}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public SetupView createSetup(UUID member, SetupCommand command) {
        var setup = Setup.create(Ids.newId(), member, details(command), clock.instant());
        if (setups.nameTaken(member, setup.details().name(), null)) {
            throw nameTaken();
        }
        try {
            setups.insert(setup, member.toString());
        } catch (SetupNameTakenException taken) {
            throw nameTaken();
        }
        return SetupView.of(setup);
    }

    /**
     * Replaces the editable fields and the active flag when {@code version} is the stored one (else
     * {@code 409 CONFLICT}). The rules are stored in the order sent, so reordering is this call with the new list. An
     * edit that changes nothing writes nothing.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public SetupView updateSetup(UUID member, UUID id, long version, boolean active, SetupCommand command) {
        var setup = owned(member, id);
        var next = details(command);
        if (setup.version() != version) {
            throw versionConflict();
        }
        if (!setup.edit(next, active, clock.instant())) {
            return SetupView.of(setup);
        }
        if (setups.nameTaken(member, next.name(), id)) {
            throw nameTaken();
        }
        try {
            if (!setups.update(setup, version, member.toString())) {
                throw versionConflict();
            }
        } catch (SetupNameTakenException taken) {
            throw nameTaken();
        }
        setup.stored();
        return SetupView.of(setup);
    }

    /** Deletes a Setup no Trade uses; one in use is {@code 409 SETUP_IN_USE} (retire it instead). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public void deleteSetup(UUID member, UUID id) {
        boolean deleted;
        try {
            deleted = setups.delete(member, id);
        } catch (SetupInUseException inUse) {
            throw new BusinessException(
                    SetupErrorCode.SETUP_IN_USE, "A trade uses this setup; retire it instead of deleting it.");
        }
        if (!deleted) {
            throw notFound();
        }
    }

    private Setup owned(UUID member, UUID id) {
        return setups.findOwned(member, id).orElseThrow(MySetups::notFound);
    }

    private static SetupDetails details(SetupCommand command) {
        try {
            return SetupDetails.of(
                    command.name(),
                    command.description(),
                    command.timeframes(),
                    command.rules(),
                    command.confluences());
        } catch (SetupRejectedException rejected) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
        }
    }

    private static BusinessException notFound() {
        return new BusinessException(SetupErrorCode.SETUP_NOT_FOUND, "Setup not found.");
    }

    private static BusinessException nameTaken() {
        return new BusinessException(SetupErrorCode.SETUP_NAME_TAKEN, "You already have a setup with this name.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The setup changed since you opened it; reload it and edit again.");
    }
}
