package com.edgefromzero.identity.totp;

import com.edgefromzero.identity.totp.application.TotpStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** In-memory store with the same conditional-update rules as the JDBC adapter. */
public final class FakeTotpStore implements TotpStore {

    private record Row(byte[] secret, Instant confirmedAt, Long lastStep) {}

    private final Map<UUID, Member> members = new HashMap<>();
    private final Map<UUID, Row> factors = new HashMap<>();
    private final Map<UUID, Map<String, Boolean>> recovery = new HashMap<>(); // hash -> used
    public final Set<UUID> passedSessions = new HashSet<>();
    public final Map<UUID, Instant> sessionCreatedAt = new HashMap<>();

    public void addMember(UUID id, String handle, boolean staff) {
        members.put(id, new Member(id, handle, staff));
    }

    @Override
    public synchronized Optional<Member> findMember(UUID userId) {
        return Optional.ofNullable(members.get(userId));
    }

    @Override
    public synchronized Optional<Factor> findFactor(UUID userId) {
        return Optional.ofNullable(factors.get(userId)).map(r -> new Factor(r.secret(), r.confirmedAt()));
    }

    @Override
    public synchronized boolean isEnabled(UUID userId) {
        var row = factors.get(userId);
        return row != null && row.confirmedAt() != null;
    }

    @Override
    public synchronized boolean replacePending(UUID userId, byte[] secretEncrypted, Instant now) {
        if (isEnabled(userId)) {
            return false;
        }
        factors.put(userId, new Row(secretEncrypted, null, null));
        return true;
    }

    @Override
    public synchronized boolean confirm(UUID userId, long step, Instant now) {
        var row = factors.get(userId);
        if (row == null || row.confirmedAt() != null) {
            return false;
        }
        factors.put(userId, new Row(row.secret(), now, step));
        return true;
    }

    @Override
    public synchronized boolean useStep(UUID userId, long step) {
        var row = factors.get(userId);
        if (row == null || row.confirmedAt() == null || (row.lastStep() != null && row.lastStep() >= step)) {
            return false;
        }
        factors.put(userId, new Row(row.secret(), row.confirmedAt(), step));
        return true;
    }

    @Override
    public synchronized void delete(UUID userId) {
        factors.remove(userId);
        recovery.remove(userId);
    }

    @Override
    public synchronized void replaceRecoveryCodes(UUID userId, List<String> hashes, Instant now) {
        var codes = new LinkedHashMap<String, Boolean>();
        hashes.forEach(h -> codes.put(h, false));
        recovery.put(userId, codes);
    }

    @Override
    public synchronized List<String> unusedRecoveryHashes(UUID userId) {
        var codes = recovery.getOrDefault(userId, Map.of());
        return new ArrayList<>(codes.entrySet().stream()
                .filter(e -> !e.getValue())
                .map(Map.Entry::getKey)
                .toList());
    }

    @Override
    public synchronized boolean markRecoveryUsed(UUID userId, String hash, Instant now) {
        var codes = recovery.get(userId);
        if (codes == null || !Boolean.FALSE.equals(codes.get(hash))) {
            return false;
        }
        codes.put(hash, true);
        return true;
    }

    @Override
    public synchronized int unusedRecoveryCount(UUID userId) {
        return unusedRecoveryHashes(userId).size();
    }

    @Override
    public synchronized Optional<Instant> liveSessionCreatedAt(UUID userId, UUID sessionId) {
        return Optional.ofNullable(sessionCreatedAt.get(sessionId));
    }

    @Override
    public synchronized boolean markSessionMfaPassed(UUID sessionId, UUID userId) {
        return passedSessions.add(sessionId);
    }
}
