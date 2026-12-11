package com.edgefromzero.journal.checklist.application;

import com.edgefromzero.journal.checklist.domain.ChecklistItem;
import java.util.List;

/** The Pre-trade checklist: the Setup's Rules in order, then up to three "Avoid: <Mistake>" items. */
public record ChecklistView(List<ChecklistItemView> items) {

    /** One item: {@code itemKey} and {@code text} are what a Plan's checklist answer stores (JRN-05). */
    public record ChecklistItemView(String itemKey, String text, ChecklistItem.Source source) {

        static ChecklistItemView of(ChecklistItem item) {
            return new ChecklistItemView(item.itemKey(), item.text(), item.source());
        }
    }

    static ChecklistView of(List<ChecklistItem> items) {
        return new ChecklistView(items.stream().map(ChecklistItemView::of).toList());
    }
}
