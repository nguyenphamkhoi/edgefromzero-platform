package com.edgefromzero.journal.share.domain;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * A text of the Trade's Plan (JRN-05) or Review (JRN-08) the owner may tick for a Shared trade (Phase 3 plan decision
 * 29), in the order the post shows them. Nothing else written by the owner can be ticked.
 */
public enum ShareField {
    THESIS("Thesis"),
    CONFLUENCES("Confluences"),
    HTF_CONTEXT("Higher-timeframe context"),
    INVALIDATION("Invalidation"),
    WENT_WELL("What went well"),
    LESSON("Lesson");

    private final String heading;

    ShareField(String heading) {
        this.heading = heading;
    }

    /** The heading the post shows above the text. */
    public String heading() {
        return heading;
    }

    /** The fields of API values (null is none); an unknown or repeated value is refused. */
    public static Set<ShareField> of(Collection<String> values) {
        var fields = EnumSet.noneOf(ShareField.class);
        if (values == null) {
            return fields;
        }
        for (var value : values) {
            var field = parse(value);
            if (!fields.add(field)) {
                throw new ShareRejectedException("fields must not repeat " + field.name() + ".");
            }
        }
        return fields;
    }

    private static ShareField parse(String value) {
        for (var field : values()) {
            if (field.name().equals(value)) {
                return field;
            }
        }
        throw new ShareRejectedException(
                "fields may hold THESIS, CONFLUENCES, HTF_CONTEXT, INVALIDATION, WENT_WELL and LESSON only.");
    }
}
