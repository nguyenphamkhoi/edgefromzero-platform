package com.edgefromzero.journal.mistake.domain;

/** One entry of the default list: its seed key, group and name. */
public record DefaultMistake(String seedKey, MistakeGroup group, String name) {}
