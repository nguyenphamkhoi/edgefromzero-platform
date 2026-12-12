package com.edgefromzero.journal.share.application;

import java.util.UUID;

/**
 * The payloads of {@code journal.trade.shared} and {@code journal.trade.unshared} version 1 (ARCHITECTURE 6.4): ids
 * only; the forum reads the post through {@code journal.facade.SharedTradeView}.
 */
public final class ShareEvents {

    public static final String SHARED = "journal.trade.shared";
    public static final String UNSHARED = "journal.trade.unshared";
    public static final int VERSION = 1;

    private ShareEvents() {}

    /** The payload of both events. */
    public record ShareChanged(UUID shareId, UUID userId) {}
}
