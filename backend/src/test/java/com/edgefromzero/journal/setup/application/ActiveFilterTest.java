package com.edgefromzero.journal.setup.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import org.junit.jupiter.api.Test;

class ActiveFilterTest {

    @Test
    void of_trueFalseAll_isActiveRetiredAll() {
        assertThat(ActiveFilter.of("true")).isEqualTo(ActiveFilter.ACTIVE);
        assertThat(ActiveFilter.of("false")).isEqualTo(ActiveFilter.RETIRED);
        assertThat(ActiveFilter.of("all")).isEqualTo(ActiveFilter.ALL);
    }

    @Test
    void of_otherValueOrNull_isValidationFailed() {
        assertThatThrownBy(() -> ActiveFilter.of("yes"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> ActiveFilter.of(null)).isInstanceOf(BusinessException.class);
    }
}
