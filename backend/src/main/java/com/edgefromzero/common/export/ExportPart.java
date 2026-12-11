package com.edgefromzero.common.export;

import com.edgefromzero.common.storage.StorageKey;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What an exporter returns: JSON-serialisable {@code data} (maps, lists, records, strings, numbers, instants) and the
 * storage keys of the member's uploads that go into the ZIP under {@code files/}.
 */
public record ExportPart(Object data, List<StorageKey> files) {

    public ExportPart {
        Objects.requireNonNull(data, "data");
        files = files == null ? List.of() : List.copyOf(files);
    }

    /** Data without uploads. */
    public static ExportPart of(Object data) {
        return new ExportPart(data, List.of());
    }

    /** The section of a module that holds no personal data yet: {@code {"items": []}}. */
    public static ExportPart empty() {
        return of(Map.of("items", List.of()));
    }
}
