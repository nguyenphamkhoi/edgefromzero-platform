package com.edgefromzero.identity.totp.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of TOTP factors and recovery codes ({@code totp_factors}, {@code recovery_codes}). */
public interface TotpStore {

    /** The member as TOTP needs it: the handle for the authenticator label and whether a staff role is held. */
    record Member(UUID id, String handle, boolean staff) {}

    /** A stored factor; {@code confirmedAt} is null while setup is pending. */
    record Factor(byte[] secretEncrypted, Instant confirmedAt) {

        public boolean confirmed() {
            return confirmedAt != null;
        }

        @Override
        public String toString() {
            return "Factor[confirmedAt=" + confirmedAt + ", secret=***]";
        }
    }

    Optional<Member> findMember(UUID userId);

    Optional<Factor> findFactor(UUID userId);

    /** Whether the account has a confirmed factor (any role). */
    boolean isEnabled(UUID userId);

    /** Stores a new unconfirmed factor, replacing an unconfirmed one; false when a confirmed factor exists. */
    boolean replacePending(UUID userId, byte[] secretEncrypted, Instant now);

    /** Confirms the pending factor in one conditional UPDATE and records the step; false when none is pending. */
    boolean confirm(UUID userId, long step, Instant now);

    /**
     * One conditional {@code UPDATE ... SET last_used_step = ? WHERE user_id = ? AND confirmed_at IS NOT NULL AND
     * (last_used_step IS NULL OR last_used_step < ?)}: true for exactly one caller per step.
     */
    boolean useStep(UUID userId, long step);

    /** Deletes the factor and its recovery codes. */
    void delete(UUID userId);

    /** Deletes the member's recovery codes and stores these BCrypt hashes. */
    void replaceRecoveryCodes(UUID userId, List<String> hashes, Instant now);

    List<String> unusedRecoveryHashes(UUID userId);

    /** Marks one unused code used in one conditional UPDATE; false when it was used already. */
    boolean markRecoveryUsed(UUID userId, String hash, Instant now);

    int unusedRecoveryCount(UUID userId);

    /** When this live session of the member was created; empty when it is revoked or not theirs. */
    Optional<Instant> liveSessionCreatedAt(UUID userId, UUID sessionId);

    /** Sets {@code mfa_passed} on a live session of this member; false when there is none. */
    boolean markSessionMfaPassed(UUID sessionId, UUID userId);
}
