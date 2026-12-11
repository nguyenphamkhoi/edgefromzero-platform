package com.edgefromzero.journal.setup.application;

import com.edgefromzero.journal.setup.domain.Setup;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code journal.setups}. Every method reads or writes only the rows of the given owner. */
public interface SetupStore {

    /** The owner's Setup; empty when it does not exist or belongs to another Member. */
    Optional<Setup> findOwned(UUID userId, UUID id);

    /** One page of the owner's Setups of {@code filter}, by name (case-insensitively), then id. */
    List<Setup> pageOf(UUID userId, ActiveFilter filter, int page, int size);

    /** How many Setups of {@code filter} the owner has. */
    long count(UUID userId, ActiveFilter filter);

    /** True when another Setup of the owner than {@code exceptId} (null: any) holds {@code name}. */
    boolean nameTaken(UUID userId, String name, UUID exceptId);

    /** Throws {@link SetupNameTakenException} when {@code setups_user_name_uq} refuses the name. */
    void insert(Setup setup, String actor);

    /**
     * Writes the editable fields and the active flag only when the stored version is {@code expectedVersion}, and raises
     * the version by one; false when it is not (another edit won, or the Setup is gone). Throws
     * {@link SetupNameTakenException} when {@code setups_user_name_uq} refuses the name.
     */
    boolean update(Setup setup, long expectedVersion, String actor);

    /**
     * Deletes the owner's Setup; false when there is none. Throws {@link SetupInUseException} when a Trade still points
     * at it ({@code trades_setup_fk}).
     */
    boolean delete(UUID userId, UUID id);

    /** Every Setup of the owner by name, for the owner's data export (IDN-12). */
    List<Setup> findAllOf(UUID userId);

    /** Deletes every Setup of the owner and answers how many, for the account deletion (IDN-13). */
    int deleteAllOf(UUID userId);
}
