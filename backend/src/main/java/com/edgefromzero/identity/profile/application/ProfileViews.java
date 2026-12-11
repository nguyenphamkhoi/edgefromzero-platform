package com.edgefromzero.identity.profile.application;

import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.profile.domain.TimeZoneId;
import java.time.Duration;
import java.util.Collection;
import java.util.List;

/** Maps store rows to what the API shows. */
final class ProfileViews {

    /** The module prefix of avatar keys: {@code public/identity/avatars/<yyyy>/<uuid>.<ext>}. */
    static final String KEY_PREFIX = "identity";

    static final Duration HANDLE_CHANGE_INTERVAL = Duration.ofDays(30);

    private ProfileViews() {}

    static ProfileView owner(ProfileStore.Row row, Collection<String> roles) {
        return new ProfileView(
                row.id(),
                row.email(),
                row.emailVerified(),
                row.handle(),
                row.displayName(),
                row.bio(),
                row.websiteUrl(),
                row.timeZone() == null ? TimeZoneId.DEFAULT : row.timeZone(),
                avatarUrl(row.avatarKey()),
                sorted(roles),
                row.trustLevel(),
                row.status(),
                row.handleChangedAt() == null ? null : row.handleChangedAt().plus(HANDLE_CHANGE_INTERVAL),
                row.createdAt());
    }

    static PublicProfile publicOf(ProfileStore.Row row, Collection<String> roles) {
        return new PublicProfile(
                row.id(),
                row.handle(),
                row.displayName(),
                avatarUrl(row.avatarKey()),
                row.bio(),
                row.websiteUrl(),
                row.createdAt(),
                row.trustLevel(),
                sorted(roles),
                null);
    }

    static String avatarUrl(String key) {
        return key == null ? null : StorageKey.parse(key, KEY_PREFIX).publicUrl();
    }

    private static List<String> sorted(Collection<String> roles) {
        return roles.stream().sorted().toList();
    }
}
