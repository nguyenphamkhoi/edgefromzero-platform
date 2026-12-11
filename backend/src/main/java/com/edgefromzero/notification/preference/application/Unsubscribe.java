package com.edgefromzero.notification.preference.application;

import com.edgefromzero.notification.newsletter.application.NewsletterSubscribers;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import com.edgefromzero.notification.preference.domain.UnsubscribeScope;
import com.edgefromzero.notification.preference.domain.UnsubscribeTokenSecret;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-04: one-click unsubscribe without a login (ADR 0030). A token turns off only what its scope names: a type scope
 * sets that type to {@code OFF}; the digest scope sets every type currently on {@code DIGEST} to {@code OFF}; the
 * subscriber scope sets the newsletter subscriber's row to {@code UNSUBSCRIBED} (NTF-07). An unknown token changes nothing; the caller answers
 * the same way for every token, and repeating it is harmless. Nothing is logged: the token is a secret.
 */
@Service
public class Unsubscribe {

    private final UnsubscribeTokenStore tokens;
    private final PreferenceStore preferences;
    private final NewsletterSubscribers subscribers;
    private final Clock clock;

    public Unsubscribe(
            UnsubscribeTokenStore tokens, PreferenceStore preferences, NewsletterSubscribers subscribers, Clock clock) {
        this.tokens = tokens;
        this.preferences = preferences;
        this.subscribers = subscribers;
        this.clock = clock;
    }

    @Transactional
    public void unsubscribeByToken(String rawToken) {
        if (rawToken == null || rawToken.isEmpty() || rawToken.length() > UnsubscribeTokenSecret.MAX_RAW_LENGTH) {
            return;
        }
        tokens.find(UnsubscribeTokenSecret.hash(rawToken)).ifPresent(this::apply);
    }

    private void apply(UnsubscribeScope scope) {
        if (scope.isSubscriber()) {
            subscribers.unsubscribe(scope.subscriberId());
            return;
        }
        var now = clock.instant();
        if (scope.isDigest()) {
            var stored = preferences.channelsOf(scope.userId());
            for (var type : PreferenceType.values()) {
                var channel = stored.getOrDefault(type, type.defaultChannel());
                if (channel == Channel.DIGEST && type.allows(Channel.OFF)) {
                    preferences.upsert(scope.userId(), type, Channel.OFF, now);
                }
            }
            return;
        }
        PreferenceType.parse(scope.type())
                .filter(type -> type.allows(Channel.OFF))
                .ifPresent(type -> preferences.upsert(scope.userId(), type, Channel.OFF, now));
    }
}
