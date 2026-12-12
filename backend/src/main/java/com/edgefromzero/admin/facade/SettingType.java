package com.edgefromzero.admin.facade;

import java.util.List;
import java.util.OptionalInt;

/**
 * The type of a setting and the limits its JSON value must keep. The admin module validates a value against them on
 * every write and every read.
 */
public sealed interface SettingType<T>
        permits SettingType.Text, SettingType.Flag, SettingType.Count, SettingType.Limit, SettingType.Links {

    /** A JSON string, trimmed, {@code minLength} to {@code maxLength} characters, no control characters. */
    record Text(int minLength, int maxLength) implements SettingType<String> {}

    /** A JSON boolean. */
    record Flag() implements SettingType<Boolean> {}

    /** A JSON integer from {@code min} to {@code max}. */
    record Count(int min, int max) implements SettingType<Integer> {}

    /** A JSON integer from {@code min} to {@code max}, or the empty string {@code ""} for no limit (an empty value). */
    record Limit(int min, int max) implements SettingType<OptionalInt> {}

    /**
     * A JSON array of at most {@code maxCount} objects {@code {name, url}}: the name trimmed, 1 to {@code maxNameLength}
     * characters; the url an absolute {@code https} address with a host, at most {@code maxUrlLength} characters.
     */
    record Links(int maxCount, int maxNameLength, int maxUrlLength) implements SettingType<List<SocialLink>> {}
}
