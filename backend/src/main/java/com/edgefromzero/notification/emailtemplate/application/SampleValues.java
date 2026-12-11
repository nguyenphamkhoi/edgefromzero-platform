package com.edgefromzero.notification.emailtemplate.application;

import com.edgefromzero.notification.email.domain.TemplateCheck;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The sample value of each variable for the template editor's preview (NTF-08), chosen by its name: {@code displayName}
 * "Alex", a link or address {@code <siteUrl>/example}, a number for counts and durations, a short paragraph for
 * {@code bodyHtml}, two entries for the list {@code items} (NTF-05), and {@code sample <name>} for anything else.
 */
final class SampleValues {

    static final String DISPLAY_NAME = "Alex";
    static final String PARAGRAPH =
            "<p>This is a short sample paragraph, so you can see how the body of an issue looks in the email.</p>";

    private SampleValues() {}

    static Map<String, Object> of(List<String> variables, String siteUrl) {
        var values = new LinkedHashMap<String, Object>();
        for (var name : variables) {
            values.put(name, name.equals(TemplateCheck.LIST_VARIABLE) ? items(siteUrl) : valueOf(name, siteUrl));
        }
        return values;
    }

    /** Two sample entries for the list of a digest (NTF-05). */
    static List<Map<String, String>> items(String siteUrl) {
        return List.of(
                Map.of("title", "Sample thread title", "link", siteUrl + "/example"),
                Map.of("title", "New post: Sample post title", "link", siteUrl + "/example"));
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
