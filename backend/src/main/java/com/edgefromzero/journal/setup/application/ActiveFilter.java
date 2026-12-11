package com.edgefromzero.journal.setup.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;

/** Which Setups a list shows: {@code active=true} the active ones, {@code false} the retired ones, {@code all} both. */
public enum ActiveFilter {
    ACTIVE,
    RETIRED,
    ALL;

    /** The filter of the {@code active} parameter; any other value is {@code 400 VALIDATION_FAILED}. */
    public static ActiveFilter of(String value) {
        return switch (value == null ? "" : value) {
            case "true" -> ACTIVE;
            case "false" -> RETIRED;
            case "all" -> ALL;
            default ->
                throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "active must be true, false or all.");
        };
    }
}
