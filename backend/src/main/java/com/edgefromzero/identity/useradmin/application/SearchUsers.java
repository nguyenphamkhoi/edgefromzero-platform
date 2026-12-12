package com.edgefromzero.identity.useradmin.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.identity.session.application.ManageSessions;
import com.edgefromzero.identity.totp.application.TotpStore;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ADM-01: an Administrator finds accounts and opens one. Read-only; the application methods check the permission. */
@Service
public class SearchUsers {

    public static final int MAX_SIZE = 100;
    static final int MAX_SANCTIONS = 50;

    private final UserAdminStore store;
    private final ManageSessions sessions;
    private final TotpStore totp;
    private final Clock clock;

    public SearchUsers(UserAdminStore store, ManageSessions sessions, TotpStore totp, Clock clock) {
        this.store = store;
        this.sessions = sessions;
        this.totp = totp;
        this.clock = clock;
    }

    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Transactional(readOnly = true)
    public UserPage search(UserFilter filter, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to 100.");
        }
        var now = clock.instant();
        return new UserPage(store.search(filter, now, page, size), page, size, store.count(filter, now));
    }

    @PreAuthorize("hasAuthority('USER_MANAGE')")
    @Transactional(readOnly = true)
    public UserDetail detail(UUID id) {
        var now = clock.instant();
        var row = store.find(id, now)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "Account not found."));
        var item = row.item();
        var live = !"DELETED".equals(item.status());
        List<SessionInfo> liveSessions = live
                ? sessions.list(id, null).stream()
                        .map(s -> new SessionInfo(s.id(), s.device(), s.ip(), s.lastUsedAt()))
                        .toList()
                : List.of();
        return new UserDetail(
                item.id(),
                item.email(),
                item.handle(),
                item.displayName(),
                item.roles(),
                item.status(),
                item.banned(),
                item.muted(),
                item.createdAt(),
                item.lastLoginAt(),
                row.emailVerifiedAt(),
                liveSessions,
                store.oauthLinksOf(id),
                totp.isEnabled(id),
                store.sanctionsOf(id, now, MAX_SANCTIONS),
                row.trustLevel(),
                row.trustLevelLocked());
    }
}
