package com.edgefromzero.journal.mistake.application;

import java.util.UUID;

/** One Mistake chosen for a Trade as the request sent it, before the checks of {@code ChosenMistake}. */
public record TradeMistakeItem(UUID mistakeId, String costR) {}
