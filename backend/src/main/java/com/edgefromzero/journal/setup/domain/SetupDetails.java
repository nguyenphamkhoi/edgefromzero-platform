package com.edgefromzero.journal.setup.domain;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * The editable fields of a Setup, checked and trimmed plain text: name 1–60 characters, description at most 2 000 (blank
 * is none), at least one timeframe without duplicates (kept shortest first), rules 0–20 items of 1–200 characters in the
 * order sent, confluences 0–20 items of 1–100 characters in the order sent (Phase 3 plan, decision 18).
 */
public record SetupDetails(
        String name, String description, List<Timeframe> timeframes, List<String> rules, List<String> confluences) {

    public static final int NAME_MAX = 60;
    public static final int DESCRIPTION_MAX = 2000;
    public static final int RULES_MAX = 20;
    public static final int RULE_MAX = 200;
    public static final int CONFLUENCES_MAX = 20;
    public static final int CONFLUENCE_MAX = 100;

    public SetupDetails {
        timeframes = List.copyOf(timeframes);
        rules = List.copyOf(rules);
        confluences = List.copyOf(confluences);
    }

    public static SetupDetails of(
            String name, String description, List<String> timeframes, List<String> rules, List<String> confluences) {
        var cleanName = name == null ? "" : name.strip();
        if (cleanName.isEmpty() || cleanName.length() > NAME_MAX) {
            throw new SetupRejectedException("name must be 1 to " + NAME_MAX + " characters.");
        }
        var cleanDescription = description == null || description.isBlank() ? null : description.strip();
        if (cleanDescription != null && cleanDescription.length() > DESCRIPTION_MAX) {
            throw new SetupRejectedException("description must be at most 2000 characters.");
        }
        return new SetupDetails(
                cleanName,
                cleanDescription,
                timeframes(timeframes),
                items("rules", rules, RULES_MAX, RULE_MAX),
                items("confluences", confluences, CONFLUENCES_MAX, CONFLUENCE_MAX));
    }

    private static List<Timeframe> timeframes(List<String> values) {
        if (values == null || values.isEmpty()) {
            throw new SetupRejectedException("timeframes must hold at least one timeframe.");
        }
        var chosen = EnumSet.noneOf(Timeframe.class);
        for (var value : values) {
            if (!chosen.add(Timeframe.of(value))) {
                throw new SetupRejectedException("timeframes must not repeat a timeframe.");
            }
        }
        return List.copyOf(chosen);
    }

    private static List<String> items(String field, List<String> values, int maxItems, int maxLength) {
        if (values == null) {
            return List.of();
        }
        if (values.size() > maxItems) {
            throw new SetupRejectedException(field + " must hold at most " + maxItems + " items.");
        }
        var clean = new ArrayList<String>(values.size());
        for (var value : values) {
            var item = value == null ? "" : value.strip();
            if (item.isEmpty() || item.length() > maxLength) {
                throw new SetupRejectedException(field + " items must be 1 to " + maxLength + " characters.");
            }
            clean.add(item);
        }
        return clean;
    }
}
