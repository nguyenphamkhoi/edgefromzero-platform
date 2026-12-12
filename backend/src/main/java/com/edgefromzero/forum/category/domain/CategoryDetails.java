package com.edgefromzero.forum.category.domain;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The editable fields of a Category, checked: name 2–50 characters, description at most 300 (blank is none), position
 * 0–9999, colour {@code #rrggbb} (stored in lower case). Name and description are trimmed plain text.
 */
public record CategoryDetails(
        String name, String description, int position, String colour, WhoCanStart whoCanStart, boolean qaMode) {

    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 50;
    public static final int DESCRIPTION_MAX = 300;
    public static final int POSITION_MAX = 9999;

    private static final Pattern COLOUR = Pattern.compile("#[0-9a-fA-F]{6}");

    public static CategoryDetails of(
            String name, String description, Integer position, String colour, String whoCanStart, Boolean qaMode) {
        var cleanName = name == null ? "" : name.strip();
        if (cleanName.length() < NAME_MIN || cleanName.length() > NAME_MAX) {
            throw new CategoryRejectedException("name must be 2 to 50 characters.");
        }
        var cleanDescription = description == null || description.isBlank() ? null : description.strip();
        if (cleanDescription != null && cleanDescription.length() > DESCRIPTION_MAX) {
            throw new CategoryRejectedException("description must be at most 300 characters.");
        }
        if (position == null || position < 0 || position > POSITION_MAX) {
            throw new CategoryRejectedException("position must be 0 to 9999.");
        }
        if (colour == null || !COLOUR.matcher(colour).matches()) {
            throw new CategoryRejectedException("colour must be #rrggbb.");
        }
        if (qaMode == null) {
            throw new CategoryRejectedException("qaMode is required.");
        }
        return new CategoryDetails(
                cleanName,
                cleanDescription,
                position,
                colour.toLowerCase(Locale.ROOT),
                WhoCanStart.of(whoCanStart),
                qaMode);
    }

    /** Every field by its API name, for an audit entry; a missing description is null. */
    public Map<String, Object> fields() {
        var fields = new LinkedHashMap<String, Object>();
        fields.put("name", name);
        fields.put("description", description);
        fields.put("position", position);
        fields.put("colour", colour);
        fields.put("whoCanStart", whoCanStart.name());
        fields.put("qaMode", qaMode);
        return fields;
    }
}
