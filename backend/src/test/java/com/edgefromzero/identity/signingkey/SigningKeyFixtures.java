package com.edgefromzero.identity.signingkey;

import com.edgefromzero.identity.signingkey.application.SigningKeyStore;
import com.edgefromzero.identity.signingkey.domain.SigningKey;
import com.edgefromzero.identity.signingkey.domain.SigningKeyStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Test doubles for the signing-key tests: a clock that moves and a store in memory (a boundary of the unit tests). */
public final class SigningKeyFixtures {

    private SigningKeyFixtures() {}

    public static final class MutableClock extends Clock {

        private Instant now;

        public MutableClock(Instant now) {
            this.now = now;
        }

        public void advance(java.time.Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    public static final class InMemoryStore implements SigningKeyStore {

        private final Map<String, SigningKey> rows = new LinkedHashMap<>();

        @Override
        public void demoteActiveExcept(String keepKid, Instant retireAfter) {
            rows.replaceAll((kid, row) -> row.status() == SigningKeyStatus.ACTIVE && !kid.equals(keepKid)
                    ? new SigningKey(
                            kid,
                            SigningKeyStatus.RETIRING,
                            row.publicJwk(),
                            row.privateKeyFile(),
                            row.activatedAt(),
                            retireAfter)
                    : row);
        }

        @Override
        public void activate(String kid, String publicJwk, String privateKeyFile, Instant now) {
            var old = rows.get(kid);
            var activatedAt = old != null && old.status() == SigningKeyStatus.ACTIVE ? old.activatedAt() : now;
            rows.put(kid, new SigningKey(kid, SigningKeyStatus.ACTIVE, publicJwk, privateKeyFile, activatedAt, null));
        }

        @Override
        public List<SigningKey> findPublished() {
            return rows.values().stream()
                    .filter(row -> row.status() != SigningKeyStatus.RETIRED)
                    .toList();
        }

        @Override
        public int retireDue(Instant now) {
            var count = new int[1];
            rows.replaceAll((kid, row) -> {
                if (row.status() == SigningKeyStatus.RETIRING
                        && !row.retireAfter().isAfter(now)) {
                    count[0]++;
                    return new SigningKey(
                            kid,
                            SigningKeyStatus.RETIRED,
                            row.publicJwk(),
                            row.privateKeyFile(),
                            row.activatedAt(),
                            row.retireAfter());
                }
                return row;
            });
            return count[0];
        }

        public List<SigningKey> all() {
            return new ArrayList<>(rows.values());
        }

        public SigningKeyStatus statusOf(String kid) {
            return rows.get(kid).status();
        }
    }
}
