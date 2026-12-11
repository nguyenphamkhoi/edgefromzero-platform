package com.edgefromzero.identity.bootstrap.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.onetimetoken.FakeOneTimeTokens;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.passwordreset.application.PasswordResetEvents.Invited;
import com.edgefromzero.identity.role.application.RoleStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BootstrapAdministratorTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    private final FakeOneTimeTokens tokens = new FakeOneTimeTokens();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final FakeStore store = new FakeStore();
    private BootstrapAdministrator bootstrap;

    @BeforeEach
    void setUp() {
        bootstrap = new BootstrapAdministrator(
                store, store, tokens, outbox, audit, Clock.fixed(NOW, ZoneOffset.UTC), "https://beta.example.test");
    }

    @Test
    void run_emptyDatabase_createsThePendingAdministratorAndOneInvitation() {
        assertThat(bootstrap.run("Admin@Example.com")).isTrue();

        assertThat(store.inserted).hasSize(1);
        var account = store.inserted.get(0);
        assertThat(account.handle().value()).isEqualTo("efz_admin");
        assertThat(account.displayName().value()).isEqualTo("Administrator");
        assertThat(account.email().value()).isEqualTo("admin@example.com");
        assertThat(account.status()).isEqualTo(AccountStatus.PENDING_VERIFICATION);
        assertThat(account.roles()).containsExactlyInAnyOrder(Role.ADMIN, Role.MEMBER);
        assertThat(store.passwordHashes).containsExactly((String) null);
        assertThat(tokens.tokens).hasSize(1);
        assertThat(tokens.tokens.get(0).purpose()).isEqualTo(TokenPurpose.INVITATION);
        assertThat(tokens.tokens.get(0).expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        var event = ArgumentCaptor.forClass(Invited.class);
        verify(outbox).publishSensitive(eq("identity"), eq("identity.user.invited"), eq(1), event.capture());
        assertThat(event.getValue().link()).startsWith("https://beta.example.test/accept-invitation#token=");
        assertThat(event.getValue().email()).isEqualTo("admin@example.com");
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.bootstrapped");
        assertThat(entry.getValue().actorId()).isNull();
        assertThat(entry.getValue().actorLabel()).isEqualTo("system");
    }

    @Test
    void run_secondStart_issuesNothingNew() {
        bootstrap.run("admin@example.com");
        store.administrators = 1; // the first start's account now holds ADMIN

        assertThat(bootstrap.run("admin@example.com")).isFalse();

        assertThat(store.inserted).hasSize(1);
        assertThat(tokens.tokens).hasSize(1);
        verify(outbox, times(1)).publishSensitive(any(), any(), anyInt(), any());
    }

    @Test
    void run_anAdministratorExists_changesNothing() {
        store.administrators = 1;

        assertThat(bootstrap.run("someone@example.com")).isFalse();

        assertThat(store.inserted).isEmpty();
        verifyNoInteractions(outbox, audit);
        assertThat(tokens.tokens).isEmpty();
    }

    @Test
    void run_liveAccountWithTheAddress_getsAdminAddedAndNoSecondAccount() {
        var id = UUID.randomUUID();
        store.existing.put("member@example.com", id);
        store.roles.put(id, EnumSet.of(Role.MEMBER));

        assertThat(bootstrap.run("member@example.com")).isTrue();

        assertThat(store.inserted).isEmpty();
        assertThat(store.roles.get(id)).containsExactlyInAnyOrder(Role.ADMIN, Role.MEMBER);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), any());
        assertThat(tokens.tokens).hasSize(1);
    }

    @Test
    void run_liveInvitationExists_issuesNoSecondInvitation() {
        var id = UUID.randomUUID();
        store.existing.put("member@example.com", id);
        store.roles.put(id, EnumSet.of(Role.MEMBER));
        tokens.save(com.edgefromzero.identity.onetimetoken.domain.OneTimeToken.issue(
                        TokenPurpose.INVITATION, id, null, NOW, Duration.ofDays(1))
                .token());

        bootstrap.run("member@example.com");

        assertThat(tokens.tokens).hasSize(1);
        verify(outbox, never()).publishSensitive(any(), any(), anyInt(), any());
    }

    @Test
    void run_blankAddress_doesNothing() {
        assertThat(bootstrap.run(" ")).isFalse();
        assertThat(bootstrap.run(null)).isFalse();

        verifyNoInteractions(outbox, audit);
    }

    private static final class FakeStore implements AccountStore, RoleStore {
        final List<Account> inserted = new ArrayList<>();
        final List<String> passwordHashes = new ArrayList<>();
        final Map<String, UUID> existing = new HashMap<>();
        final Map<UUID, Set<Role>> roles = new HashMap<>();
        int administrators;

        @Override
        public Optional<ExistingAccount> findLiveByEmail(EmailAddress email) {
            var id = existing.get(email.value());
            return id == null ? Optional.empty() : Optional.of(new ExistingAccount(id, "Member"));
        }

        @Override
        public void insert(Account account, String passwordHash) {
            inserted.add(account);
            passwordHashes.add(passwordHash);
        }

        @Override
        public Optional<LiveAccount> findLive(UUID userId) {
            return Optional.empty();
        }

        @Override
        public Set<Role> rolesOf(UUID userId) {
            return roles.getOrDefault(userId, Set.of());
        }

        @Override
        public void lockAdministratorRows() {}

        @Override
        public int countLiveAdministrators() {
            return administrators;
        }

        @Override
        public void replaceRoles(UUID userId, Set<Role> from, Set<Role> to, String actor) {
            roles.put(userId, to);
        }
    }
}
