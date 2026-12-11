package com.edgefromzero.journal.rule.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Rule alerts part of the owner's data export (decision 32). */
@Component
public class RuleAlertExport {

    private final RuleAlertStore store;

    public RuleAlertExport(RuleAlertStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedRuleAlert> ruleAlertsOf(UUID userId) {
        return store.findAllOf(userId);
    }
}
