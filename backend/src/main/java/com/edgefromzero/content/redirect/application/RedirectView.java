package com.edgefromzero.content.redirect.application;

import com.edgefromzero.content.redirect.domain.Redirect;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** A Redirect as Administrators see it; {@code lastHitAt} is null until the first {@code 301}. */
public record RedirectView(
        UUID id,
        String fromPath,
        String toPath,
        int statusCode,
        long hits,
        @Nullable Instant lastHitAt,
        Instant createdAt) {

    static RedirectView of(Redirect redirect) {
        return new RedirectView(
                redirect.id(),
                redirect.from().value(),
                redirect.to().value(),
                redirect.statusCode(),
                redirect.hits(),
                redirect.lastHitAt(),
                redirect.createdAt());
    }
}
