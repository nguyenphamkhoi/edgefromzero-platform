package com.edgefromzero.journal.image.application;

import com.edgefromzero.journal.image.domain.TradeImage;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistence of {@code journal.trade_images}. Every method reads or writes only the rows of the given owner. */
public interface TradeImageStore {

    /**
     * Locks the owner's Trade row until the transaction ends, so two additions to one Trade count its images one after the
     * other; false when the Trade does not exist or belongs to another member.
     */
    boolean lockOwnedTrade(UUID userId, UUID tradeId);

    /** Whether the Trade exists and is the owner's (no lock). */
    boolean tradeExists(UUID userId, UUID tradeId);

    /** How many images (files and links) the owner's Trade holds. */
    int countOf(UUID userId, UUID tradeId);

    void insert(TradeImage image, String actor);

    Optional<TradeImage> findOwned(UUID userId, UUID id);

    /** The images of the owner's Trade by stage (before entry first), then by time added. */
    List<TradeImage> listOf(UUID userId, UUID tradeId);

    /** Writes the stage and the caption. */
    void update(TradeImage image, String actor);

    /** Deletes the owner's image and answers it; empty when there is none (or a parallel delete took it). */
    Optional<TradeImage> deleteOwned(UUID userId, UUID id);

    /** Deletes every image of the owner's Trades {@code tradeIds} and answers them. */
    List<TradeImage> deleteOfTrades(UUID userId, Collection<UUID> tradeIds);

    /** The ids among the owner's Trades {@code tradeIds} that hold at least one image or link (JRN-03's undo). */
    Set<UUID> tradesWithImages(UUID userId, Collection<UUID> tradeIds);

    /** Every image of the owner, oldest first, for the data export. */
    List<TradeImage> findAllOf(UUID userId);

    /** Deletes every image of the owner and answers them (account deletion). */
    List<TradeImage> deleteAllOf(UUID userId);
}
