package com.edgefromzero.notification.digest.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.notification.digest.domain.DigestFrequency;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-05: the signed-in Member reads and sets how often they get the digest. Own row only ({@code user_id = member});
 * any signed-in account may call these. No audit entry (a Member's own setting).
 */
@Service
public class MyDigestSettings {

    private final DigestStore store;
    private final Clock clock;

    public MyDigestSettings(DigestStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DigestSettingsView getMyDigestSettings(UUID member) {
        return new DigestSettingsView(store.frequencyOf(member).orElse(DigestFrequency.DEFAULT));
    }

    @Transactional
    public DigestSettingsView setMyDigestFrequency(UUID member, DigestFrequency frequency) {
        if (frequency == null) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "frequency is required.");
        }
        store.upsert(member, frequency, clock.instant());
        return new DigestSettingsView(frequency);
    }
}
