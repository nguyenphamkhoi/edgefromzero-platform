package com.edgefromzero.journal.mistake.domain;

/** The editable fields of a Mistake, checked: a group and a plain-text name of 2–60 characters after trimming. */
public record MistakeDetails(MistakeGroup group, String name) {

    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 60;

    public static MistakeDetails of(String group, String name) {
        var cleanGroup = MistakeGroup.of(group);
        var cleanName = name == null ? "" : name.strip();
        if (cleanName.length() < NAME_MIN || cleanName.length() > NAME_MAX) {
            throw new MistakeRejectedException("name must be " + NAME_MIN + " to " + NAME_MAX + " characters.");
        }
        return new MistakeDetails(cleanGroup, cleanName);
    }
}
