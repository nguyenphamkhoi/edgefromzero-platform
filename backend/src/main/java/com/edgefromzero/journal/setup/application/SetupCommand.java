package com.edgefromzero.journal.setup.application;

import java.util.List;

/** The editable fields of a Setup as the request sent them, before the checks of {@code SetupDetails}. */
public record SetupCommand(
        String name, String description, List<String> timeframes, List<String> rules, List<String> confluences) {}
