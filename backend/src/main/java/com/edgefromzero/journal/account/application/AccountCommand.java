package com.edgefromzero.journal.account.application;

import org.springframework.lang.Nullable;

/** The fields of a Trading account as the request sent them, checked by {@code AccountDetails.of}. */
public record AccountCommand(
        String name,
        @Nullable String broker,
        String platform,
        String kind,
        String currency,
        Integer serverUtcOffsetMinutes,
        String startingBalance) {}
