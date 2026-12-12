package com.edgefromzero.journal.trade.application;

import com.edgefromzero.journal.trade.domain.Trade;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence of {@code journal.trades} with its {@code trade_exits} and {@code trade_tags}. Every method reads or
 * writes only the rows of the given owner.
 */
public interface TradeStore {

    /** The owner's Trade with its Exits and Tags; empty when it does not exist or belongs to another member. */
    Optional<Trade> findOwned(UUID userId, UUID id);

    /** The account name and currency, symbol and Setup name of the owner's Trade, read in one query. */
    Optional<TradeView.Labels> labelsOf(UUID userId, UUID id);

    /** One page of the owner's Trades of {@code filter}, newest entry first ({@code coalesce(opened_at, created_at)}). */
    List<TradeListItem> pageOf(UUID userId, TradeFilter filter, int page, int size);

    /** How many Trades of the owner match {@code filter}. */
    long count(UUID userId, TradeFilter filter);

    /** Writes a new Trade with its Exits and Tags. */
    void insert(Trade trade, String actor);

    /**
     * Writes every field, the Exits and the Tags when the stored version is {@code expectedVersion}, and raises the
     * version by one; false (and nothing written) when it is not.
     */
    boolean update(Trade trade, long expectedVersion, String actor);

    /** Deletes the owner's Trade with its child rows; false when there is none. */
    boolean delete(UUID userId, UUID id);

    /**
     * The owner's Trades of {@code accountId} whose {@code external_position_id} is one of {@code positionIds}, with
     * their Exits and Tags, by position id (JRN-03: the upsert by position id, {@code trades_account_position_uq}).
     */
    Map<String, Trade> findByPositions(UUID userId, UUID accountId, Collection<String> positionIds);

    /** The ids of the owner's Trades created by the Import batch (JRN-03). */
    List<UUID> idsImportedBy(UUID userId, UUID importBatchId);

    /** Deletes the owner's Trades created by the Import batch with their child rows; their ids (JRN-03 undo). */
    List<UUID> deleteImportedBy(UUID userId, UUID importBatchId);

    /** Every Trade of the owner with its Exits and Tags, newest entry first, for the data export (IDN-12). */
    List<Trade> findAllOf(UUID userId);

    /** Deletes every Trade of the owner with its Exits and Tags and answers how many Trades (IDN-13). */
    int deleteAllOf(UUID userId);
}
