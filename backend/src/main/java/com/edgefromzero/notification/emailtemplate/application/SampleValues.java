package com.edgefromzero.notification.emailtemplate.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The sample value of each variable for the template editor's preview (NTF-08), chosen by its name: {@code displayName}
 * "Alex", a link or address {@code <siteUrl>/example}, a number for counts and durations, a short paragraph for
 * {@code bodyHtml}, and {@code sample <name>} for anything else.
 */
final class SampleValues {

    static final String DISPLAY_NAME = "Alex";
    static final String PARAGRAPH =
            "<p>This is a short sample paragraph, so you can see how the body of an issue looks in the email.</p>";

    private SampleValues() {}

    static Map<String, Object> of(List<String> variables, String siteUrl) {
        var values = new LinkedHashMap<String, Object>();
        for (var name : variables) {
            values.put(name, valueOf(name, siteUrl));
        }
        return values;
    }

    static String valueOf(String name, String siteUrl) {
        var lower = name.toLowerCase(Locale.ROOT);
        if (name.equals("displayName")) {
            return DISPLAY_NAME;
        }
        if (name.equals("bodyHtml")) {
            return PARAGRAPH;
        }
        if (lower.equals("link") || lower.endsWith("url") || lower.endsWith("link")) {
            return siteUrl + "/example";
        }
        if (lower.startsWith("expiresin") || lower.endsWith("count")) {
            return "3";
        }
        return "sample " + name;
    }
}
