package com.edgefromzero.identity.session.api;

/**
 * Answer of {@code POST /api/v1/auth/refresh}: the new access token and its lifetime in seconds; the rotated refresh
 * token travels only in its cookie.
 */
public record RefreshResponse(String accessToken, long expiresIn) {

    @Override
    public String toString() {
        return "RefreshResponse[accessToken=***]";
    }
}
