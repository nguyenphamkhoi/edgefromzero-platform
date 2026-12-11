package com.edgefromzero.journal.instrument.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.journal.instrument.application.InstrumentPage;
import com.edgefromzero.journal.instrument.application.InstrumentView;
import com.edgefromzero.journal.instrument.application.ManageInstruments;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** JRN-01: the caller's Instruments. {@code JOURNAL_USE} and the owner check are on the application methods. */
@RestController
@RequestMapping("/api/v1/journal/instruments")
class InstrumentController {

    private final ManageInstruments instruments;

    InstrumentController(ManageInstruments instruments) {
        this.instruments = instruments;
    }

    @GetMapping
    InstrumentPage listMyInstruments(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return instruments.listMyInstruments(subject(jwt), page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    InstrumentView createInstrument(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody InstrumentRequest request) {
        return instruments.createInstrument(subject(jwt), request.toCommand());
    }

    @PutMapping("/{id}")
    InstrumentView updateInstrument(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateInstrumentRequest request) {
        return instruments.updateInstrument(subject(jwt), id, request.version(), request.toCommand());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteInstrument(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        instruments.deleteInstrument(subject(jwt), id);
    }

    private static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
