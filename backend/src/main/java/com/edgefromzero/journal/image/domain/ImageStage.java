package com.edgefromzero.journal.image.domain;

/** The moment of the Trade a screenshot belongs to (JRN-06), in the order the panel shows them. */
public enum ImageStage {
    BEFORE_ENTRY,
    AT_ENTRY,
    AT_EXIT,
    REVIEW;

    /** The stage of {@code value}; anything else is refused. */
    public static ImageStage of(String value) {
        if (value != null) {
            for (var stage : values()) {
                if (stage.name().equals(value)) {
                    return stage;
                }
            }
        }
        throw new ImageRejectedException("stage must be BEFORE_ENTRY, AT_ENTRY, AT_EXIT or REVIEW.");
    }
}
