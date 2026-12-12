package com.edgefromzero.notification.digest.application;

import com.edgefromzero.notification.digest.domain.DigestFrequency;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The digest part of a member's data export (Phase 2 plan decision 33): the frequency, chosen or the default. */
@Component
public class DigestExport {

    private final DigestStore store;

    DigestExport(DigestStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public DigestFrequency frequencyOf(UUID userId) {
        return store.frequencyOf(userId).orElse(DigestFrequency.DEFAULT);
    }
}
