package com.edgefromzero.notification.preference.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.notification.email.domain.DeliveryScope;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PreferenceRulesTest {

    @Test
    void preferenceType_everyNotificationType_hasAPreference() {
        for (var type : NotificationType.values()) {
            assertThat(PreferenceType.of(type).name()).isEqualTo(type.name());
        }
    }

    @Test
    void preferenceType_defaultsOfDecision10() {
        assertThat(PreferenceType.REPLY_IN_WATCHED.defaultChannel()).isEqualTo(Channel.DIGEST);
        assertThat(PreferenceType.MENTION.defaultChannel()).isEqualTo(Channel.EMAIL);
        assertThat(PreferenceType.ANSWER_ACCEPTED.defaultChannel()).isEqualTo(Channel.IN_APP);
        assertThat(PreferenceType.REPORT_OUTCOME.defaultChannel()).isEqualTo(Channel.IN_APP);
        assertThat(PreferenceType.MODERATION_QUEUE.defaultChannel()).isEqualTo(Channel.IN_APP);
        assertThat(PreferenceType.NEW_POST.defaultChannel()).isEqualTo(Channel.DIGEST);
        assertThat(PreferenceType.NEW_POST.allows(Channel.IN_APP)).isFalse();
        assertThat(PreferenceType.NEW_POST.allows(Channel.EMAIL)).isFalse();
    }

    @Test
    void preferenceType_visibility_byPermissionAndPhase() {
        assertThat(PreferenceType.MODERATION_QUEUE.visibleTo(List.of())).isFalse();
        assertThat(PreferenceType.MODERATION_QUEUE.visibleTo(List.of("MODERATION_QUEUE")))
                .isTrue();
        assertThat(PreferenceType.RULE_ALERT.visibleTo(List.of("MODERATION_QUEUE")))
                .isFalse();
        assertThat(PreferenceType.MENTION.visibleTo(List.of())).isTrue();
        assertThat(PreferenceType.parse("mention")).isEmpty();
        assertThat(PreferenceType.parse(null)).isEmpty();
    }

    @Test
    void channel_onlyOffWritesNoRow() {
        assertThat(Channel.OFF.writesRow()).isFalse();
        assertThat(Channel.IN_APP.writesRow()).isTrue();
        assertThat(Channel.EMAIL.writesRow()).isTrue();
        assertThat(Channel.DIGEST.writesRow()).isTrue();
    }

    @Test
    void unsubscribeScope_memberOrSubscriber_neverBothOrNeither() {
        var user = UUID.randomUUID();
        var subscriber = UUID.randomUUID();

        assertThat(UnsubscribeScope.ofDelivery(user, "MENTION", null))
                .isEqualTo(UnsubscribeScope.ofMember(user, "MENTION"));
        assertThat(UnsubscribeScope.ofDelivery(user, "NEWSLETTER", subscriber).isSubscriber())
                .isTrue();
        assertThat(UnsubscribeScope.ofMember(user, "DIGEST").isDigest()).isTrue();
        assertThatThrownBy(() -> new UnsubscribeScope(user, "MENTION", subscriber))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UnsubscribeScope(null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UnsubscribeScope.ofMember(user, " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UnsubscribeScope.ofMember(user, "NEWSLETTER"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tokenSecret_is256RandomBitsAndHidesTheRawToken() {
        var secret = UnsubscribeTokenSecret.generate();

        assertThat(secret.raw()).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(secret.hash()).hasSize(64).isEqualTo(UnsubscribeTokenSecret.hash(secret.raw()));
        assertThat(secret.toString()).doesNotContain(secret.raw());
    }

    @Test
    void deliveryScope_newsletterNeedsTheSubscriber_othersNone() {
        var subscriber = UUID.randomUUID();

        assertThat(DeliveryScope.of(NotificationType.MENTION).type()).isEqualTo("MENTION");
        assertThat(DeliveryScope.digest().type()).isEqualTo("DIGEST");
        assertThat(DeliveryScope.newsletter(subscriber).subscriberId()).isEqualTo(subscriber);
        assertThatThrownBy(() -> new DeliveryScope("NEWSLETTER", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DeliveryScope("DIGEST", subscriber)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DeliveryScope(null, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
