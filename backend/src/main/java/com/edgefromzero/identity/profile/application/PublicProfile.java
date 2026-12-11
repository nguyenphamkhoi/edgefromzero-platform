package com.edgefromzero.identity.profile.application;

import com.edgefromzero.identity.sanction.application.SanctionView;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The public fields only: never the email, the status or sessions. The {@code id}, which the forum already shows as an
 * author id, is the target of a Member Report (FRM-12). {@code sanctions} (the active ones) is set only for staff
 * holding {@code SANCTION_VIEW} and is absent from every other answer.
 */
public record PublicProfile(
        UUID id,
        String handle,
        String displayName,
        @Nullable String avatarUrl,
        @Nullable String bio,
        @Nullable String websiteUrl,
        Instant joinedAt,
        int trustLevel,
        List<String> roles,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<SanctionView> sanctions) {

    public PublicProfile withSanctions(List<SanctionView> active) {
        return new PublicProfile(
                id, handle, displayName, avatarUrl, bio, websiteUrl, joinedAt, trustLevel, roles, List.copyOf(active));
    }
}
