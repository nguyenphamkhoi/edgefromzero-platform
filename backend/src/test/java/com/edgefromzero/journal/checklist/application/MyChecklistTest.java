package com.edgefromzero.journal.checklist.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.journal.checklist.application.ChecklistView.ChecklistItemView;
import com.edgefromzero.journal.checklist.domain.ChecklistItem.Source;
import com.edgefromzero.journal.checklist.domain.ClosedTrade;
import com.edgefromzero.journal.setup.FakeSetupStore;
import com.edgefromzero.journal.setup.application.SetupErrorCode;
import com.edgefromzero.journal.setup.domain.Setup;
import com.edgefromzero.journal.setup.domain.SetupDetails;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MyChecklistTest {

    private static final Instant NOW = Instant.parse("2026-12-11T09:00:00Z");

    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID mistakeId = UUID.randomUUID();
    private final FakeSetupStore setups = new FakeSetupStore();
    private final MyChecklist checklist = new MyChecklist(
            setups,
            (userId, limit) -> userId.equals(ada)
                    ? List.of(new ClosedTrade(
                            UUID.randomUUID(), NOW, List.of(new ClosedTrade.UsedMistake(mistakeId, "Moved the stop"))))
                    : List.of());

    private Setup setup(UUID owner, boolean active) {
        var setup = new Setup(
                UUID.randomUUID(),
                owner,
                SetupDetails.of("Breakout", null, List.of("H1"), List.of("Trend on H4", "Volume rises"), List.of()),
                active,
                NOW,
                NOW,
                0);
        setups.insert(setup, owner.toString());
        return setup;
    }

    @Test
    void getMyChecklist_withSetup_givesItsRulesThenTheAvoidItems() {
        var setup = setup(ada, true);

        var view = checklist.getMyChecklist(ada, setup.id());

        assertThat(view.items())
                .containsExactly(
                        new ChecklistItemView("rule:" + setup.id() + ":1", "Trend on H4", Source.SETUP_RULE),
                        new ChecklistItemView("rule:" + setup.id() + ":2", "Volume rises", Source.SETUP_RULE),
                        new ChecklistItemView("avoid:" + mistakeId, "Avoid: Moved the stop", Source.AVOID_MISTAKE));
    }

    @Test
    void getMyChecklist_retiredSetup_stillGivesItsRules() {
        var setup = setup(ada, false);

        assertThat(checklist.getMyChecklist(ada, setup.id()).items()).hasSize(3);
    }

    @Test
    void getMyChecklist_withoutSetup_givesOnlyTheAvoidItems() {
        assertThat(checklist.getMyChecklist(ada, null).items())
                .extracting(ChecklistItemView::source)
                .containsExactly(Source.AVOID_MISTAKE);
    }

    @Test
    void getMyChecklist_anotherMembersOrUnknownSetup_isSetupNotFound() {
        var bobs = setup(bob, true);

        for (var id : List.of(bobs.id(), UUID.randomUUID())) {
            assertThatThrownBy(() -> checklist.getMyChecklist(ada, id))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(SetupErrorCode.SETUP_NOT_FOUND));
        }
    }
}
