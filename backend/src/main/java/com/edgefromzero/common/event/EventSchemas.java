package com.edgefromzero.common.event;

import java.util.List;

/**
 * The schemas that own event tables. A schema name reaches SQL only through {@link #require}, so it can never carry
 * anything but one of these six words.
 */
public final class EventSchemas {

    public static final List<String> ALL = List.of("identity", "content", "forum", "journal", "notification", "admin");

    private EventSchemas() {}

    public static String require(String schema) {
        if (schema == null || !ALL.contains(schema)) {
            throw new IllegalArgumentException("Unknown event schema: " + schema);
        }
        return schema;
    }
}
