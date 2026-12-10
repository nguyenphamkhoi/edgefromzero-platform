package com.edgefromzero.identity.oauth.infrastructure;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** GitHub's {@code /user/emails} answer: only the primary address that GitHub has verified counts. */
final class GithubEmails {

    private GithubEmails() {}

    static Optional<String> primaryVerified(List<Map<String, Object>> emails) {
        if (emails == null) {
            return Optional.empty();
        }
        return emails.stream()
                .filter(entry ->
                        Boolean.TRUE.equals(entry.get("primary")) && Boolean.TRUE.equals(entry.get("verified")))
                .map(entry -> entry.get("email"))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .findFirst();
    }
}
