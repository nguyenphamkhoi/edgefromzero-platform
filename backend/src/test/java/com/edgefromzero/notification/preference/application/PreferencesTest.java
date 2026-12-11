package com.edgefromzero.notification.preference.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.notification.email.domain.NotificationErrorCode;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.newsletter.FakeNewsletterSubscriberStore;
import com.edgefromzero.notification.newsletter.application.NewsletterSubscribers;
import com.edgefromzero.notification.newsletter.domain.SubscriberStatus;
import com.edgefromzero.notification.preference.FakePreferenceStore;
import com.edgefromzero.notification.preference.FakeUnsubscribeTokenStore;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import com.edgefromzero.notification.preference.domain.UnsubscribeScope;
import com.edgefromzero.notification.preference.domain.UnsubscribeTokenSecret;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PreferencesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final Set<String> MEMBER = Set.of("FORUM_POST");
    private static final Set<String> MODERATOR = Set.of("FORUM_POST", "MODERATION_QUEUE");

    private final FakePreferenceStore store = new FakePreferenceStore();
    private final FakeUnsubscribeTokenStore tokenStore = new FakeUnsubscribeTokenStore();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final MyPreferences mine = new MyPreferences(store, clock);
    private final ChannelDecision decision = new ChannelDecision(store);
    private final UnsubscribeTokens tokens = new UnsubscribeTokens(tokenStore, clock);
    private final FakeNewsletterSubscriberStore subscriberStore = new FakeNewsletterSubscriberStore();
    private final Unsubscribe unsubscribe =
            new Unsubscribe(tokenStore, store, new NewsletterSubscribers(subscriberStore, clock), clock);
    private final PreferenceErasure erasure = new PreferenceErasure(store, tokenStore);
    private final PreferenceExport export = new PreferenceExport(store);

    private final UUID ada = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private Channel channelOf(UUID member, PreferenceType type) {
        return store.channelsOf(member).get(type);
    }

    // list

    @Test
    void list_member_showsTheFiveTypesWithTheirDefaultsAndNoModerationQueue() {
        var views = mine.listMyNotificationPreferences(ada, MEMBER);

        assertThat(views)
                .extracting(PreferenceView::type)
                .containsExactly(
                        PreferenceType.REPLY_IN_WATCHED,
                        PreferenceType.MENTION,
                        PreferenceType.ANSWER_ACCEPTED,
                        PreferenceType.REPORT_OUTCOME,
                        PreferenceType.NEW_POST);
        assertThat(views)
                .extracting(PreferenceView::channel)
                .containsExactly(Channel.DIGEST, Channel.EMAIL, Channel.IN_APP, Channel.IN_APP, Channel.DIGEST);
        assertThat(views.get(4).allowedChannels()).containsExactly(Channel.DIGEST, Channel.OFF);
        assertThat(views.get(0).allowedChannels())
                .containsExactly(Channel.IN_APP, Channel.EMAIL, Channel.DIGEST, Channel.OFF);
    }

    @Test
    void list_moderator_alsoShowsTheModerationQueue() {
        var views = mine.listMyNotificationPreferences(ada, MODERATOR);

        assertThat(views).extracting(PreferenceView::type).contains(PreferenceType.MODERATION_QUEUE);
        assertThat(views).extracting(PreferenceView::type).doesNotContain(PreferenceType.RULE_ALERT);
    }

    @Test
    void list_storedRow_replacesTheDefaultButKeepsItShown() {
        store.upsert(ada, PreferenceType.MENTION, Channel.OFF, NOW);

        var mention = mine.listMyNotificationPreferences(ada, MEMBER).get(1);

        assertThat(mention.channel()).isEqualTo(Channel.OFF);
        assertThat(mention.defaultChannel()).isEqualTo(Channel.EMAIL);
    }

    // set

    @Test
    void set_allowedChannel_isStoredAndReturned() {
        var view = mine.setMyNotificationPreference(ada, MEMBER, "REPLY_IN_WATCHED", Channel.EMAIL);

        assertThat(view.channel()).isEqualTo(Channel.EMAIL);
        assertThat(channelOf(ada, PreferenceType.REPLY_IN_WATCHED)).isEqualTo(Channel.EMAIL);
        assertThat(channelOf(bob, PreferenceType.REPLY_IN_WATCHED)).isNull();
    }

    @Test
    void set_newPostByEmail_isChannelNotAllowed() {
        assertThatThrownBy(() -> mine.setMyNotificationPreference(ada, MEMBER, "NEW_POST", Channel.EMAIL))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(NotificationErrorCode.CHANNEL_NOT_ALLOWED);
        assertThat(channelOf(ada, PreferenceType.NEW_POST)).isNull();
    }

    @Test
    void set_unknownReservedOrHiddenType_isNotFound() {
        for (var type : List.of("NOPE", "RULE_ALERT", "WEEKLY_REVIEW_DUE", "MODERATION_QUEUE", "mention")) {
            assertThatThrownBy(() -> mine.setMyNotificationPreference(ada, MEMBER, type, Channel.OFF))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).errorCode())
                    .isEqualTo(CommonErrorCode.NOT_FOUND);
        }
    }

    @Test
    void set_moderationQueueWithThePermission_isStored() {
        mine.setMyNotificationPreference(ada, MODERATOR, "MODERATION_QUEUE", Channel.EMAIL);

        assertThat(channelOf(ada, PreferenceType.MODERATION_QUEUE)).isEqualTo(Channel.EMAIL);
    }

    @Test
    void set_missingChannel_isValidationFailed() {
        assertThatThrownBy(() -> mine.setMyNotificationPreference(ada, MEMBER, "MENTION", null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(CommonErrorCode.VALIDATION_FAILED);
    }

    // channel decision

    @Test
    void channelsOf_rowOrDefault_forEveryRecipient() {
        store.upsert(ada, PreferenceType.REPLY_IN_WATCHED, Channel.EMAIL, NOW);

        var channels = decision.channelsOf(Set.of(ada, bob), NotificationType.REPLY_IN_WATCHED);

        assertThat(channels).containsEntry(ada, Channel.EMAIL).containsEntry(bob, Channel.DIGEST);
        assertThat(store.batchedReads).isEqualTo(1);
    }

    @Test
    void channelsOf_reservedType_isInApp() {
        assertThat(decision.channelsOf(Set.of(ada), NotificationType.RULE_ALERT))
                .containsEntry(ada, Channel.IN_APP);
    }

    // tokens and unsubscribe

    @Test
    void issue_storesOnlyTheHashWithTheScope_andEachCallIsAFreshToken() {
        var scope = UnsubscribeScope.ofMember(ada, "MENTION");

        var first = tokens.issue(scope);
        var second = tokens.issue(scope);

        assertThat(first).isNotEqualTo(second).hasSize(43);
        assertThat(tokenStore.tokens).doesNotContainKey(first);
        assertThat(tokenStore.tokens).containsEntry(UnsubscribeTokenSecret.hash(first), scope);
        assertThat(tokenStore.tokens).hasSize(2);
    }

    @Test
    void unsubscribe_typeToken_turnsOnlyThatTypeOff_andEarlierTokensKeepWorking() {
        store.upsert(ada, PreferenceType.REPORT_OUTCOME, Channel.EMAIL, NOW);
        var old = tokens.issue(UnsubscribeScope.ofMember(ada, "MENTION"));
        tokens.issue(UnsubscribeScope.ofMember(ada, "MENTION"));

        unsubscribe.unsubscribeByToken(old);
        unsubscribe.unsubscribeByToken(old);

        assertThat(channelOf(ada, PreferenceType.MENTION)).isEqualTo(Channel.OFF);
        assertThat(channelOf(ada, PreferenceType.REPORT_OUTCOME)).isEqualTo(Channel.EMAIL);
        assertThat(channelOf(bob, PreferenceType.MENTION)).isNull();
    }

    @Test
    void unsubscribe_digestToken_turnsOffEveryTypeOnDigest_storedOrByDefault() {
        store.upsert(ada, PreferenceType.ANSWER_ACCEPTED, Channel.DIGEST, NOW);
        store.upsert(ada, PreferenceType.MENTION, Channel.EMAIL, NOW);

        unsubscribe.unsubscribeByToken(tokens.issue(UnsubscribeScope.ofMember(ada, UnsubscribeScope.DIGEST)));

        assertThat(channelOf(ada, PreferenceType.ANSWER_ACCEPTED)).isEqualTo(Channel.OFF);
        assertThat(channelOf(ada, PreferenceType.REPLY_IN_WATCHED)).isEqualTo(Channel.OFF);
        assertThat(channelOf(ada, PreferenceType.NEW_POST)).isEqualTo(Channel.OFF);
        assertThat(channelOf(ada, PreferenceType.MENTION)).isEqualTo(Channel.EMAIL);
        assertThat(channelOf(ada, PreferenceType.REPORT_OUTCOME)).isNull();
    }

    @Test
    void unsubscribe_subscriberToken_unsubscribesThatSubscriberOnly() {
        var leaving = confirmedSubscriber("leaving@example.com");
        var staying = confirmedSubscriber("staying@example.com");

        unsubscribe.unsubscribeByToken(tokens.issue(UnsubscribeScope.ofSubscriber(leaving.id)));
        unsubscribe.unsubscribeByToken(tokens.issue(UnsubscribeScope.ofSubscriber(leaving.id)));

        assertThat(leaving.status).isEqualTo(SubscriberStatus.UNSUBSCRIBED);
        assertThat(leaving.unsubscribedAt).isEqualTo(NOW);
        assertThat(leaving.version).isEqualTo(1);
        assertThat(staying.status).isEqualTo(SubscriberStatus.CONFIRMED);
        assertThat(store.channelsOf(ada)).isEmpty();
    }

    private FakeNewsletterSubscriberStore.Row confirmedSubscriber(String email) {
        var row = new FakeNewsletterSubscriberStore.Row();
        row.id = UUID.randomUUID();
        row.email = email;
        row.status = SubscriberStatus.CONFIRMED;
        row.source = "form";
        row.confirmedAt = NOW;
        row.createdAt = NOW;
        subscriberStore.rows.put(email, row);
        return row;
    }

    @Test
    void unsubscribe_unknownEmptyOrOverlongToken_changesNothing() {
        unsubscribe.unsubscribeByToken(UnsubscribeTokenSecret.generate().raw());
        unsubscribe.unsubscribeByToken("");
        unsubscribe.unsubscribeByToken(null);
        unsubscribe.unsubscribeByToken("x".repeat(500));

        assertThat(store.channelsOf(ada)).isEmpty();
    }

    @Test
    void unsubscribe_typeTheCodeNoLongerKnows_changesNothing() {
        unsubscribe.unsubscribeByToken(tokens.issue(UnsubscribeScope.ofMember(ada, "SOMETHING_OLD")));

        assertThat(store.channelsOf(ada)).isEmpty();
    }

    // erasure and export

    @Test
    void eraseOf_deletesTheMembersRowsAndTokensOnly() {
        store.upsert(ada, PreferenceType.MENTION, Channel.OFF, NOW);
        store.upsert(bob, PreferenceType.MENTION, Channel.OFF, NOW);
        tokens.issue(UnsubscribeScope.ofMember(ada, "MENTION"));
        tokens.issue(UnsubscribeScope.ofMember(bob, "MENTION"));

        assertThat(erasure.eraseOf(ada)).isEqualTo(2);
        assertThat(erasure.eraseOf(ada)).isZero();

        assertThat(store.channelsOf(bob)).hasSize(1);
        assertThat(tokenStore.tokens).hasSize(1);
    }

    @Test
    void preferencesOf_listsTheStoredRows() {
        store.upsert(ada, PreferenceType.MENTION, Channel.OFF, NOW);

        assertThat(export.preferencesOf(ada))
                .containsExactly(new PreferenceStore.ExportedPreference("MENTION", Channel.OFF, NOW));
    }
}
