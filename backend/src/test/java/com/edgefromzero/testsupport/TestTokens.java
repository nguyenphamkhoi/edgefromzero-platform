package com.edgefromzero.testsupport;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.role.domain.RolePermissions;
import com.edgefromzero.identity.token.application.AccessTokenClaims;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Mints access tokens with chosen roles, permissions and {@code mfa} through the real {@link AccessTokenIssuer}. */
public final class TestTokens {

    private final AccessTokenIssuer issuer;

    public TestTokens(AccessTokenIssuer issuer) {
        this.issuer = issuer;
    }

    /** A token whose permissions come from the role map, as a login would issue it. */
    public String of(UUID userId, boolean emailVerified, boolean mfa, Role... roles) {
        var list = Arrays.asList(roles);
        return custom(
                userId,
                list.stream().map(Role::name).toList(),
                RolePermissions.permissionNames(list, emailVerified, mfa),
                mfa);
    }

    /** A member token (roles by the role map) that carries this session id as {@code sid}. */
    public String ofSession(UUID userId, UUID sessionId, Role... roles) {
        var list = Arrays.asList(roles);
        return issuer.issue(new AccessTokenClaims(
                userId,
                sessionId,
                list.stream().map(Role::name).toList(),
                RolePermissions.permissionNames(list, true, false),
                false));
    }

    /** A token with exactly these claims. */
    public String custom(UUID userId, List<String> roles, List<String> permissions, boolean mfa) {
        return issuer.issue(new AccessTokenClaims(userId, UUID.randomUUID(), roles, permissions, mfa));
    }
}
