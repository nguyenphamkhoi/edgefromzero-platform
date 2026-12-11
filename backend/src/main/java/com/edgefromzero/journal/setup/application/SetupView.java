package com.edgefromzero.journal.setup.application;

import com.edgefromzero.journal.setup.domain.Setup;
import com.edgefromzero.journal.setup.domain.Timeframe;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A Setup as its owner reads it; {@code rules} and {@code confluences} in the order the owner sent them. */
public record SetupView(
        UUID id,
        String name,
        @Nullable String description,
        List<Timeframe> timeframes,
        List<String> rules,
        List<String> confluences,
        boolean active,
        long version) {

    /** The view of a Setup; also the shape of a Setup in the data export. */
    public static SetupView of(Setup setup) {
        var details = setup.details();
        return new SetupView(
                setup.id(),
                details.name(),
                details.description(),
                details.timeframes(),
                details.rules(),
                details.confluences(),
                setup.active(),
                setup.version());
    }
}
