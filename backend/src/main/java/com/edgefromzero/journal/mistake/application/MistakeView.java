package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.journal.mistake.domain.Mistake;
import com.edgefromzero.journal.mistake.domain.MistakeGroup;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Mistake as its owner reads it: {@code isDefault} when copied from the default list, {@code mergedIntoId} when it
 * was merged, and the number of the owner's Trades that have it.
 */
public record MistakeView(
        UUID id,
        MistakeGroup group,
        String name,
        @JsonProperty("isDefault") boolean isDefault,
        boolean retired,
        @Nullable UUID mergedIntoId,
        long tradeCount) {

    public static MistakeView of(Mistake mistake, long tradeCount) {
        return new MistakeView(
                mistake.id(),
                mistake.details().group(),
                mistake.details().name(),
                mistake.isDefault(),
                mistake.retired(),
                mistake.mergedIntoId(),
                tradeCount);
    }
}
