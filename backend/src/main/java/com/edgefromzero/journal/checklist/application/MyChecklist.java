package com.edgefromzero.journal.checklist.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.journal.checklist.domain.ChecklistBuilder;
import com.edgefromzero.journal.setup.application.SetupErrorCode;
import com.edgefromzero.journal.setup.application.SetupStore;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * JRN-12: the Pre-trade checklist of the signed-in Member ({@code JOURNAL_USE}), read only from the caller's rows. A
 * retired Setup still gives its Rules (a Trade may already have it); another Member's Setup answers
 * {@code 404 SETUP_NOT_FOUND}, as an unknown one does, whatever the caller's roles. The answers are saved with the Plan
 * (JRN-05). Not audited; no event.
 */
@Service
public class MyChecklist {

    private final SetupStore setups;
    private final ChecklistStore checklist;

    public MyChecklist(SetupStore setups, ChecklistStore checklist) {
        this.setups = setups;
        this.checklist = checklist;
    }

    /** The items for {@code setupId} (null: only the "avoid" items). */
    @PreAuthorize("hasAuthority('JOURNAL_USE')")
    @Transactional(readOnly = true)
    public ChecklistView getMyChecklist(UUID member, @Nullable UUID setupId) {
        List<String> rules = List.of();
        if (setupId != null) {
            rules = setups.findOwned(member, setupId)
                    .orElseThrow(() -> new BusinessException(SetupErrorCode.SETUP_NOT_FOUND, "Setup not found."))
                    .details()
                    .rules();
        }
        var recent = checklist.latestClosedTrades(member, ChecklistBuilder.RECENT_TRADES);
        return ChecklistView.of(ChecklistBuilder.build(setupId, rules, recent));
    }
}
