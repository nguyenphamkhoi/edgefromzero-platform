package com.edgefromzero.forum.moderation.application;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * Who moderates: a holder of {@code FORUM_MODERATE} with the request's address (null when there is none), or the system
 * ({@code id} null), as CMS-08's subscriber and FRM-12's automatic hide act.
 */
public record ModerationActor(@Nullable UUID id, @Nullable String ip) {

    static final String SYSTEM = "system";

    /** The system actor: no account, no address; audited as {@code system}. */
    public static ModerationActor system() {
        return new ModerationActor(null, null);
    }

    public boolean isSystem() {
        return id == null;
    }

    /** The value of {@code updated_by}: the account id, or {@code system}. */
    String rowActor() {
        return id == null ? SYSTEM : id.toString();
    }
}
