package com.edgefromzero.forum.report.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.forum.report.application.QueueFilter.QueueSort;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class QueueFilterTest {

    private static final Instant NINE = Instant.parse("2026-12-12T09:00:00Z");
    private static final Instant TEN = Instant.parse("2026-12-12T10:00:00Z");

    @Test
    void parse_blankOrNamedValue_givesTheSort() {
        assertThat(QueueSort.parse(null)).isEqualTo(QueueSort.OLDEST);
        assertThat(QueueSort.parse(" ")).isEqualTo(QueueSort.OLDEST);
        assertThat(QueueSort.parse("oldest")).isEqualTo(QueueSort.OLDEST);
        assertThat(QueueSort.parse(" mostReported ")).isEqualTo(QueueSort.MOST_REPORTED);
    }

    @Test
    void parse_unknownValue_isValidationFailed() {
        assertThatThrownBy(() -> QueueSort.parse("MOST_REPORTED"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
    }

    @Test
    void check_validFilters_passes() {
        QueueFilter.none().check();
        new QueueFilter(null, null, null, 1, NINE, NINE, QueueSort.OLDEST).check();
        new QueueFilter(null, null, null, null, NINE, TEN, QueueSort.MOST_REPORTED).check();
    }

    @Test
    void check_minReportsBelowOneOrFromAfterTo_isValidationFailed() {
        assertThatThrownBy(() -> new QueueFilter(null, null, null, 0, null, null, QueueSort.OLDEST).check())
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> new QueueFilter(null, null, null, null, TEN, NINE, QueueSort.OLDEST).check())
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(CommonErrorCode.VALIDATION_FAILED));
    }
}
