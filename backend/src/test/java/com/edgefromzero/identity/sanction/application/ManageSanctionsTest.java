package com.edgefromzero.identity.sanction.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.sanction.FakeSanctionStore;
import com.edgefromzero.identity.sanction.domain.SanctionKind;
import com.edgefromzero.identity.session.application.RefreshTokenStore;
import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** IDN-16 rules without Spring or a database: terms, protected targets, one active sanction, expiry, lift, events. */
class ManageSanctionsTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeSanctionStore store = new FakeSanctionStore();
    private final RefreshTokenStore sessions = mock(RefreshTokenStore.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ManageSanctions service = new ManageSanctions(store, sessions, outbox, audit, clock);

    private final UUID admin = store.add("root", Role.MEMBER, Role.ADMIN);
    private final UUID moderator = store.add("mod", Role.MEMBER, Role.MODERATOR);
    private final UUID member = store.add("bob", Role.MEMBER);

    private static String code(Throwable thrown) {
        return ((BusinessException) thrown).errorCode().code();
    }

    private AuditEntry auditEntry() {
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        return entry.getValue();
    }

    @Test
    void ban_untilADate_storesItRevokesSessionsPublishesEventAndAudit() {
        var until = NOW.plus(Duration.ofDays(7));

        var view = service.ban(admin, member, "  Spam in the forum  ", until, "203.0.113.5");

        assertThat(view.kind()).isEqualTo(SanctionKind.BAN);
        assertThat(view.reason()).isEqualTo("Spam in the forum");
        assertThat(view.until()).isEqualTo(until);
        assertThat(view.issuedBy()).isEqualTo("root");
        assertThat(view.issuedAt()).isEqualTo(NOW);
        assertThat(store.isBanned(member, NOW)).isTrue();
        verify(sessions).revokeAllSessions(member, NOW);
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.banned"), eq(1), payload.capture());
        assertThat(payload.getValue()).isEqualTo(new SanctionEvents.UserBanned(member, until));
        var entry = auditEntry();
        assertThat(entry.action()).isEqualTo("user.banned");
        assertThat(entry.actorLabel()).isEqualTo("root");
        assertThat(entry.targetId()).isEqualTo(member.toString());
        assertThat(entry.ip()).isEqualTo("203.0.113.5");
        assertThat(entry.after()).containsEntry("reason", "Spam in the forum").containsEntry("until", until.toString());
    }

    @Test
    void ban_withoutEnd_isPermanent() {
        var view = service.ban(admin, member, "Repeated abuse", null, null);

        assertThat(view.until()).isNull();
        assertThat(store.isBanned(member, NOW.plus(Duration.ofDays(3650)))).isTrue();
    }

    @Test
    void ban_invalidReasonOrPastEnd_isValidationFailedAndChangesNothing() {
        assertThatThrownBy(() -> service.ban(admin, member, "no", null, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("VALIDATION_FAILED"));
        assertThatThrownBy(() -> service.ban(admin, member, "Valid reason", NOW, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("VALIDATION_FAILED"));

        assertThat(store.rows).isEmpty();
        verifyNoInteractions(outbox, audit, sessions);
    }

    @Test
    void ban_unknownOrDeletedAccount_isNotFound() {
        var gone = store.add("gone");
        store.markDeleted(gone);

        assertThatThrownBy(() -> service.ban(admin, UUID.randomUUID(), "Valid reason", null, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
        assertThatThrownBy(() -> service.ban(admin, gone, "Valid reason", null, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
    }

    @Test
    void ban_alreadyBanned_isAlreadyBanned() {
        service.ban(admin, member, "First reason", null, null);

        assertThatThrownBy(() -> service.ban(admin, member, "Second reason", null, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ALREADY_BANNED"));
        assertThat(store.rows).hasSize(1);
    }

    @Test
    void ban_afterTheEarlierBanRanOut_liftsTheOldRowAndStartsANewOne() {
        service.ban(admin, member, "First reason", NOW.plus(Duration.ofDays(1)), null);
        clock.advance(Duration.ofDays(2));

        service.ban(admin, member, "Second reason", null, null);

        assertThat(store.rows).hasSize(2);
        assertThat(store.rows.get(0).liftedBy).isEqualTo("system");
        assertThat(store.rows.get(1).liftedAt).isNull();
    }

    @Test
    void ban_yourselfOrAnAdministrator_isProtected() {
        var other = store.add("root2", Role.MEMBER, Role.ADMIN);

        assertThatThrownBy(() -> service.ban(admin, admin, "Valid reason", null, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("SANCTION_TARGET_PROTECTED"));
        assertThatThrownBy(() -> service.ban(admin, other, "Valid reason", null, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("SANCTION_TARGET_PROTECTED"));
        verifyNoInteractions(outbox, audit, sessions);
    }

    @Test
    void ban_aModerator_isAllowed() {
        service.ban(admin, moderator, "Valid reason", null, null);

        assertThat(store.isBanned(moderator, NOW)).isTrue();
    }

    @Test
    void mute_untilADate_storesItAndPublishesChangedAndAudit() {
        var until = NOW.plus(Duration.ofDays(3));

        var view = service.mute(moderator, member, "Heated argument", until, "203.0.113.5");

        assertThat(view.kind()).isEqualTo(SanctionKind.MUTE);
        assertThat(store.isBanned(member, NOW)).isFalse();
        verify(sessions, never()).revokeAllSessions(any(), any());
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), payload.capture());
        assertThat(payload.getValue()).isEqualTo(new SanctionEvents.UserChanged(member, List.of("mute")));
        assertThat(auditEntry().action()).isEqualTo("user.muted");
    }

    @Test
    void mute_withoutEndOrBeyondOneYear_isValidationFailed() {
        assertThatThrownBy(() -> service.mute(moderator, member, "Valid reason", null, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("VALIDATION_FAILED"));
        assertThatThrownBy(() -> service.mute(moderator, member, "Valid reason", NOW.plus(Duration.ofDays(367)), null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("VALIDATION_FAILED"));
    }

    @Test
    void mute_alreadyMuted_isAlreadyMuted() {
        var until = NOW.plus(Duration.ofDays(1));
        service.mute(moderator, member, "First reason", until, null);

        assertThatThrownBy(() -> service.mute(moderator, member, "Second reason", until, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("ALREADY_MUTED"));
    }

    @Test
    void mute_aBannedMember_isIndependentOfTheBan() {
        service.ban(admin, member, "Valid reason", null, null);

        service.mute(moderator, member, "Valid reason", NOW.plus(Duration.ofDays(1)), null);

        assertThat(store.rows).hasSize(2);
    }

    @Test
    void mute_staffByAModerator_isProtectedButAnAdministratorMayMuteStaff() {
        var author = store.add("writer", Role.MEMBER, Role.AUTHOR);
        var until = NOW.plus(Duration.ofDays(1));

        assertThatThrownBy(() -> service.mute(moderator, author, "Valid reason", until, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("SANCTION_TARGET_PROTECTED"));
        assertThatThrownBy(() -> service.mute(moderator, admin, "Valid reason", until, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("SANCTION_TARGET_PROTECTED"));
        assertThatThrownBy(() -> service.mute(moderator, moderator, "Valid reason", until, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("SANCTION_TARGET_PROTECTED"));
        service.mute(admin, author, "Valid reason", until, null);

        assertThat(store.rows).hasSize(1);
    }

    @Test
    void unban_activeBan_liftsItPublishesChangedAndAudit() {
        service.ban(admin, member, "Valid reason", null, null);

        service.unban(admin, member, "203.0.113.5");

        assertThat(store.isBanned(member, NOW)).isFalse();
        assertThat(store.rows.get(0).liftedBy).isEqualTo(admin.toString());
        var payload = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), payload.capture());
        assertThat(payload.getValue()).isEqualTo(new SanctionEvents.UserChanged(member, List.of("ban")));
    }

    @Test
    void unban_noActiveBanOrAnExpiredOne_isNotFound() {
        assertThatThrownBy(() -> service.unban(admin, member, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));

        service.ban(admin, member, "Valid reason", NOW.plus(Duration.ofDays(1)), null);
        clock.advance(Duration.ofDays(2));

        assertThatThrownBy(() -> service.unban(admin, member, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
    }

    @Test
    void unban_unknownAccount_isNotFound() {
        assertThatThrownBy(() -> service.unban(admin, UUID.randomUUID(), null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
    }

    @Test
    void unmute_activeMute_liftsItAndAuditsIt() {
        service.mute(moderator, member, "Valid reason", NOW.plus(Duration.ofDays(1)), null);

        service.unmute(moderator, member, null);

        assertThat(store.rows.get(0).liftedAt).isEqualTo(NOW);
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, org.mockito.Mockito.times(2)).record(eq("identity"), entry.capture());
        assertThat(entry.getAllValues().get(1).action()).isEqualTo("user.unmuted");
    }

    @Test
    void unmute_withoutActiveMute_isNotFound() {
        assertThatThrownBy(() -> service.unmute(moderator, member, null))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
    }

    @Test
    void isBanned_expiredBan_isFalseWithoutAnyJob() {
        service.ban(admin, member, "Valid reason", NOW.plus(Duration.ofDays(1)), null);
        assertThat(store.isBanned(member, clock.instant())).isTrue();

        clock.advance(Duration.ofDays(1));

        assertThat(store.isBanned(member, clock.instant())).isFalse();
    }
}
