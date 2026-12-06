package com.edgefromzero.identity.role.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.role.FakeRoleStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ChangeRolesTest {

    private final FakeRoleStore store = new FakeRoleStore();
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
    private final ChangeRoles service = new ChangeRoles(store, outbox, audit, clock);

    private final UUID admin = store.add("root", Role.MEMBER, Role.ADMIN);
    private final UUID member = store.add("bob", Role.MEMBER);

    @Test
    void change_grantsRole_storesItAddsMemberAndPublishesEventAndAudit() {
        var result = service.change(admin, member, List.of("MODERATOR"), "203.0.113.5");

        assertThat(result.roles()).containsExactly("MEMBER", "MODERATOR");
        assertThat(store.held(member)).containsExactlyInAnyOrder(Role.MEMBER, Role.MODERATOR);
        verify(outbox).publish(eq("identity"), eq("identity.user.changed"), eq(1), any());
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().action()).isEqualTo("user.roles-changed");
        assertThat(entry.getValue().targetType()).isEqualTo("user");
        assertThat(entry.getValue().targetId()).isEqualTo(member.toString());
        assertThat(entry.getValue().actorLabel()).isEqualTo("root");
        assertThat(entry.getValue().ip()).isEqualTo("203.0.113.5");
        assertThat(entry.getValue().before()).containsEntry("roles", List.of("MEMBER"));
        assertThat(entry.getValue().after()).containsEntry("roles", List.of("MEMBER", "MODERATOR"));
    }

    @Test
    void change_sameRoles_isOkWithoutEventOrAudit() {
        var result = service.change(admin, member, List.of("MEMBER"), null);

        assertThat(result.roles()).containsExactly("MEMBER");
        verifyNoInteractions(outbox, audit);
    }

    @Test
    void change_emptyList_keepsMember() {
        var result = service.change(admin, member, List.of(), null);

        assertThat(result.roles()).containsExactly("MEMBER");
    }

    @Test
    void change_unknownRole_isValidationFailed() {
        assertThatThrownBy(() -> service.change(admin, member, List.of("ROOT"), null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode().code()).isEqualTo("VALIDATION_FAILED"));
        verifyNoInteractions(outbox, audit);
    }

    @Test
    void change_unknownAccount_isNotFound() {
        assertThatThrownBy(() -> service.change(admin, UUID.randomUUID(), List.of("AUTHOR"), null))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode().code()).isEqualTo("NOT_FOUND"));
    }

    @Test
    void change_removingTheOnlyAdministrator_isLastAdministrator() {
        assertThatThrownBy(() -> service.change(admin, admin, List.of("MEMBER"), null))
                .isInstanceOf(LastAdministratorException.class);
        assertThat(store.held(admin)).contains(Role.ADMIN);
        assertThat(store.locks).isEqualTo(1);
        verifyNoInteractions(outbox, audit);
    }

    @Test
    void change_removingOneOfTwoAdministrators_succeeds() {
        var second = store.add("second", Role.MEMBER, Role.ADMIN);

        service.change(admin, second, List.of("AUTHOR"), null);

        assertThat(store.held(second)).isEqualTo(Set.of(Role.MEMBER, Role.AUTHOR));
    }

    @Test
    void change_grantingAdmin_doesNotLockAdministratorRows() {
        service.change(admin, member, List.of("ADMIN"), null);

        assertThat(store.locks).isZero();
    }
}
