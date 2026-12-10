package com.edgefromzero.identity.oauth.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.identity.IdentityModuleConfig;
import com.edgefromzero.identity.oauth.domain.OAuthProvider;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** IDN-08: a member's own linked logins. The account is always the token's subject, so another member's link is simply not found. */
@Service
public class OAuthLinks {

    static final String UNLINKED = "user.oauth-unlinked";

    private final OAuthStore store;
    private final AuditRecorder audit;
    private final Clock clock;

    public OAuthLinks(OAuthStore store, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<OAuthStore.Link> list(UUID userId) {
        return store.findLinks(userId);
    }

    /**
     * {@code 404} when the member has no such link, {@code 409 PASSWORD_REQUIRED} when it is the last way in: no password
     * and no other linked login.
     */
    @Transactional
    public void unlink(UUID userId, String providerId, String ip) {
        var provider = OAuthProvider.fromId(providerId).orElseThrow(OAuthLinks::notFound);
        var links = store.findLinks(userId);
        if (links.stream().noneMatch(link -> link.provider() == provider)) {
            throw notFound();
        }
        if (links.size() == 1 && !store.hasPassword(userId)) {
            throw new BusinessException(
                    OAuthErrorCode.PASSWORD_REQUIRED, "Set a password before you remove your last way to log in.");
        }
        if (!store.deleteLink(userId, provider)) {
            throw notFound(); // removed by a parallel request
        }
        audit.record(
                IdentityModuleConfig.SCHEMA,
                new AuditEntry(
                        userId,
                        store.handleOf(userId).orElse(userId.toString()),
                        UNLINKED,
                        "user",
                        userId.toString(),
                        ip,
                        Map.of("provider", provider.id()),
                        null,
                        clock.instant()));
    }

    private static BusinessException notFound() {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "No such linked login.");
    }
}
