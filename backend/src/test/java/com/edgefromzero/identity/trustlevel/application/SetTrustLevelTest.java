package com.edgefromzero.identity.trustlevel.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.identity.trustlevel.FakeTrustLevelStore;
import com.edgefromzero.identity.trustlevel.domain.TrustLevels.Setting;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** IDN-15's override without Spring (the permission is checked by {@code TrustLevelIT}). */
class SetTrustLevelTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    private final FakeTrustLevelStore store = new FakeTrustLevelStore();
    private OutboxPublisher outbox;
    private AuditRecorder audit;
    private SetTrustLevel service;
    private FakeTrustLevelStore.Row admin;

    @BeforeEach
    void setUp() {
        outbox = mock(OutboxPublisher.class);
        audit = mock(AuditRecorder.class);
        service = new SetTrustLevel(store, outbox, audit, Clock.fixed(NOW, ZoneOffset.UTC));
        admin = store.add("ACTIVE", NOW, 0, false);
    }

    @Test
    void set_levelThreeUnlocked_storesItLockedWithEventAndAudit() {
        var target = store.add("ACTIVE", NOW, 1, false);

        var result = service.set(admin.id, target.id, 3, false, "203.0.113.5");

        assertThat(result).isEqualTo(new Setting(3, true));
        assertThat(target.level).isEqualTo(3);
        assertThat(target.locked).isTrue();
        verify(outbox).publish(eq("identity"), eq(TrustLevelEvents.USER_CHANGED), eq(1), any());
        var entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(eq("identity"), entry.capture());
        assertThat(entry.getValue().actorId()).isEqualTo(admin.id);
        assertThat(entry.getValue().actorLabel()).isEqualTo(admin.handle);
        assertThat(entry.getValue().ip()).isEqualTo("203.0.113.5");
        assertThat(entry.getValue().before()).isEqualTo(Map.of("level", 1, "locked", false));
        assertThat(entry.getValue().after()).isEqualTo(Map.of("level", 3, "locked", true));
    }

    @Test
    void set_sameLevelAndLock_writesNothing() {
        var target = store.add("ACTIVE", NOW, 2, true);

        assertThat(service.set(admin.id, target.id, 2, true, null)).isEqualTo(new Setting(2, true));

        verifyNoInteractions(outbox, audit);
    }

    @Test
    void set_absentOrDeletedTarget_isNotFound() {
        var deleted = store.add("DELETED", NOW, 0, false);

        for (var id : new UUID[] {UUID.randomUUID(), deleted.id}) {
            assertThatThrownBy(() -> service.set(admin.id, id, 1, true, null))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).errorCode())
                    .isEqualTo(CommonErrorCode.NOT_FOUND);
        }
        verifyNoInteractions(outbox, audit);
    }

    @Test
    void set_levelOutOfRange_isValidationFailed() {
        var target = store.add("ACTIVE", NOW, 0, false);

        assertThatThrownBy(() -> service.set(admin.id, target.id, 4, true, null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(CommonErrorCode.VALIDATION_FAILED);
    }
}
