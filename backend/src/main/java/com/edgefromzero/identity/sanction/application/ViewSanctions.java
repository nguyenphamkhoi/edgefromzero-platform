package com.edgefromzero.identity.sanction.application;

import java.time.Clock;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** IDN-16: the active sanctions shown on a member's public page, to staff with {@code SANCTION_VIEW} only. */
@Service
public class ViewSanctions {

    private final SanctionStore store;
    private final Clock clock;

    public ViewSanctions(SanctionStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('SANCTION_VIEW')")
    @Transactional(readOnly = true)
    public List<SanctionView> activeByHandle(String handle) {
        return store.activeByHandle(handle, clock.instant());
    }
}
