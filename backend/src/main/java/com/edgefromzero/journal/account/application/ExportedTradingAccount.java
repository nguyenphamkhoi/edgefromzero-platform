package com.edgefromzero.journal.account.application;

import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A Trading account in the owner's data export ({@code journal.json}); the login hash is left out. */
public record ExportedTradingAccount(
        UUID id,
        String name,
        @Nullable String broker,
        String platform,
        String kind,
        String currency,
        int serverUtcOffsetMinutes,
        String startingBalance,
        boolean archived,
        Instant createdAt) {}
