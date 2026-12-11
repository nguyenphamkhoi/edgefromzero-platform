package com.edgefromzero.journal.instrument.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.journal.instrument.domain.Instrument;
import com.edgefromzero.journal.instrument.domain.InstrumentRejectedException;
import com.edgefromzero.journal.instrument.domain.InstrumentSpec;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-01: a Member keeps their Instruments. Every method needs {@code JOURNAL_USE} and reads or writes only the
 * caller's rows ({@code user_id = member}): another member's Instrument answers {@code 404 INSTRUMENT_NOT_FOUND}, an
 * Administrator's token included (ADR 0024). Not audited, no event.
 */
@Service
public class ManageInstruments {

    public static final int MAX_SIZE = 100;

    private final InstrumentStore instruments;
    private final InstrumentDefaults defaults;
    private final Clock clock;

    public ManageInstruments(InstrumentStore instruments, InstrumentDefaults defaults, Clock clock) {
        this.instruments = instruments;
        this.defaults = defaults;
        this.clock = clock;
    }

    /**
     * The caller's Instruments by symbol. The first read copies the default list into the caller's rows (decision 6), so
     * this read writes once and is not read-only.
     */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public InstrumentPage listMyInstruments(UUID member, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw invalid("page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        defaults.seedIfNone(member, clock.instant());
        var items = instruments.page(member, page, size).stream()
                .map(InstrumentView::of)
                .toList();
        return new InstrumentPage(items, page, size, instruments.count(member));
    }

    /** A new Instrument; a symbol another of the caller's Instruments has (case ignored) is {@code 409}. */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public InstrumentView createInstrument(UUID member, InstrumentCommand command) {
        var spec = spec(command);
        if (instruments.symbolTaken(member, spec.symbol(), null)) {
            throw symbolTaken();
        }
        var instrument = Instrument.create(Ids.newId(), member, spec, clock.instant());
        try {
            instruments.insert(instrument, member.toString());
        } catch (InstrumentSymbolTakenException taken) {
            throw symbolTaken();
        }
        return InstrumentView.of(instrument);
    }

    /** Replaces the specification when {@code version} is the stored one (else {@code 409 CONFLICT}). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public InstrumentView updateInstrument(UUID member, UUID id, long version, InstrumentCommand command) {
        var spec = spec(command);
        var instrument = instruments.find(member, id).orElseThrow(ManageInstruments::notFound);
        if (instrument.version() != version) {
            throw versionConflict();
        }
        if (instruments.symbolTaken(member, spec.symbol(), id)) {
            throw symbolTaken();
        }
        instrument.change(spec, clock.instant());
        try {
            if (!instruments.update(instrument, version, member.toString())) {
                throw versionConflict();
            }
        } catch (InstrumentSymbolTakenException taken) {
            throw symbolTaken();
        }
        return InstrumentView.of(instrument, version + 1);
    }

    /** Deletes an Instrument no Trade uses; one in use is {@code 409 INSTRUMENT_IN_USE} (decision 34). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional
    public void deleteInstrument(UUID member, UUID id) {
        boolean deleted;
        try {
            deleted = instruments.delete(member, id);
        } catch (InstrumentInUseException inUse) {
            throw new BusinessException(
                    InstrumentErrorCode.INSTRUMENT_IN_USE, "Trades use this instrument, so it cannot be deleted.");
        }
        if (!deleted) {
            throw notFound();
        }
    }

    private static InstrumentSpec spec(InstrumentCommand command) {
        try {
            return InstrumentSpec.of(
                    command.symbol(),
                    command.contractSize(),
                    command.tickSize(),
                    command.tickValue(),
                    command.digits(),
                    command.quoteCurrency());
        } catch (InstrumentRejectedException rejected) {
            throw invalid(rejected.getMessage());
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, message);
    }

    private static BusinessException notFound() {
        return new BusinessException(InstrumentErrorCode.INSTRUMENT_NOT_FOUND, "Instrument not found.");
    }

    private static BusinessException symbolTaken() {
        return new BusinessException(
                InstrumentErrorCode.INSTRUMENT_SYMBOL_TAKEN, "Another of your instruments has this symbol.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The instrument changed since you opened it; reload it and edit again.");
    }
}
