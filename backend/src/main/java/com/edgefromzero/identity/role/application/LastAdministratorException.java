package com.edgefromzero.identity.role.application;

import com.edgefromzero.common.error.BusinessException;

/** The last Administrator cannot lose the role. */
public class LastAdministratorException extends BusinessException {

    public LastAdministratorException() {
        super(RoleErrorCode.LAST_ADMINISTRATOR, "The last Administrator cannot lose the role.");
    }
}
