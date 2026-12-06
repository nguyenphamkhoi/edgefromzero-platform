package com.edgefromzero.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import org.junit.jupiter.api.Test;

class QuotaGuardTest {

    @Test
    void check_exactlyAtTheLimit_passes() {
        assertThatCode(() -> QuotaGuard.check(400, 100, 500)).doesNotThrowAnyException();
    }

    @Test
    void check_oneByteOverTheLimit_isQuotaExceeded() {
        assertThatThrownBy(() -> QuotaGuard.check(400, 101, 500))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(StorageErrorCode.QUOTA_EXCEEDED));
    }

    @Test
    void check_alreadyOverTheLimit_isQuotaExceeded() {
        assertThatThrownBy(() -> QuotaGuard.check(600, 0, 500)).isInstanceOf(BusinessException.class);
    }

    @Test
    void check_hugeValues_doNotOverflow() {
        assertThatThrownBy(() -> QuotaGuard.check(1, Long.MAX_VALUE, Long.MAX_VALUE))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void check_negativeValue_isRejected() {
        assertThatThrownBy(() -> QuotaGuard.check(-1, 0, 10)).isInstanceOf(IllegalArgumentException.class);
    }
}
