package com.edgefromzero.identity.login.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Answer of {@code POST /api/v1/auth/login}: {@code {accessToken, expiresIn, mfaRequired: false}} with the refresh cookie,
 * or {@code {mfaRequired: true, mfaTicket}} without one. Absent fields are left out of the JSON.
 *
 * @param expiresIn lifetime of the access token in seconds
 * @param mfaTicket single-use ticket (5 minutes) for the second-factor step
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoginResponse(String accessToken, Long expiresIn, boolean mfaRequired, String mfaTicket) {

    public static LoginResponse tokens(String accessToken, long expiresIn) {
        return new LoginResponse(accessToken, expiresIn, false, null);
    }

    static LoginResponse mfa(String ticket) {
        return new LoginResponse(null, null, true, ticket);
    }

    @Override
    public String toString() {
        return "LoginResponse[mfaRequired=" + mfaRequired + ", secrets=***]";
    }
}
