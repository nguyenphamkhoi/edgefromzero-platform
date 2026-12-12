package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.journal.mistake.domain.MistakeGroup;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A Mistake in the owner's data export, with the Trades that have it and their estimated costs in R. */
public record ExportedMistake(
        UUID id,
        MistakeGroup group,
        String name,
        boolean fromDefaults,
        boolean retired,
        @Nullable UUID mergedIntoId,
        Instant createdAt,
        List<OnTrade> trades) {

    /** One Trade that has the Mistake; {@code costR} a decimal string or null. */
    public record OnTrade(UUID tradeId, @Nullable String costR) {}
}
